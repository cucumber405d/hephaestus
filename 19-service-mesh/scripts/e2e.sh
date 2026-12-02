#!/usr/bin/env bash
# End-to-end checks of 19 on kind, after scripts/deploy-local.sh: the API through the ingress, every pod in the mesh,
# mTLS (STRICT) against a pod outside the mesh, L4 and L7 authorization, weights, and the mesh retrying on its own.
# The last check is the gate of the plan: if the HTTPRoute retry is not applied, mesh retries need another API.
#   19-service-mesh/scripts/e2e.sh
set -Eeuo pipefail
cd "$(dirname "$0")/.."   # 19-service-mesh
source scripts/lib.sh
trap 'echo "FAIL  line $LINENO: $BASH_COMMAND" >&2' ERR
trap 'faults_reset_all; scripts/route.sh 100 0 plain >/dev/null 2>&1 || true' EXIT

echo "==> probes"
kubectl get namespace "$OUTSIDE_NS" >/dev/null 2>&1 || kubectl create namespace "$OUTSIDE_NS" >/dev/null
for sa in gateway ordering drill; do probe "$sa" >/dev/null; done
probe default "$OUTSIDE_NS" >/dev/null
ok "probe pods as gateway, ordering, drill; one outside the mesh"

echo "==> 1. API through the ingress"
[ "$(code -H 'API-Version: 2' "$INGRESS/api/stock/ANVIL-01")" = 200 ] || fail "stock"
[ "$(code "$INGRESS/api/orders/availability/BULK-01")" = 200 ] || fail "availability (Ordering -> Inventory)"
[ "$(code -H 'Content-Type: application/json' -d '{"lines":[{"sku":"BULK-01","quantity":1}]}' "$INGRESS/api/orders")" = 201 ] \
    || fail "order"
[ "$(code -H 'Content-Type: application/json' -d '{"lines":[{"sku":"TONGS-01","quantity":1}]}' "$INGRESS/api/orders")" = 409 ] \
    || fail "out of stock must stay 409"
[ "$(code -H 'Content-Type: application/json' -d '{}' "$INGRESS/api/reservations")" = 404 ] \
    || fail "internal API must stay hidden at the gateway"
ok "stock 200, availability 200, order 201, out of stock 409, internal API 404"

echo "==> 2. every pod of 19 is in the mesh"
uncaptured=$(k get pods -l 'app.kubernetes.io/name in (gateway,ordering,inventory)' \
    -o jsonpath='{range .items[*]}{.metadata.name}{" "}{.metadata.annotations.ambient\.istio\.io/redirection}{"\n"}{end}' \
    | tr -d '\r' | awk '$2 != "enabled" {print $1}')
[ -z "$uncaptured" ] || fail "pods not captured by ztunnel: $uncaptured"
ok "gateway, ordering, inventory pods: ambient redirection enabled"

echo "==> 3. STRICT mTLS: plaintext from outside the mesh is refused, except at the edge"
# Ordering has no authorization policy: a refused connection here can only come from STRICT mTLS (Inventory would
# also refuse through its L4 policy, which proves nothing about mTLS). The Gateway is the PERMISSIVE edge.
status=$(as_outside "curl -s -o /dev/null -w '%{http_code}' -m 5 http://ordering.$NS/api/orders/availability/BULK-01 || true")
[ "$status" = 000 ] || fail "outside -> ordering answered $status (expected a reset connection: STRICT)"
ok "outside the mesh -> ordering: connection reset (STRICT)"
status=$(as_outside "curl -s -o /dev/null -w '%{http_code}' -m 5 -H 'API-Version: 2' http://gateway.$NS/api/stock/ANVIL-01 || true")
[ "$status" = 200 ] || fail "outside -> gateway answered $status (expected 200: the PERMISSIVE edge)"
ok "outside the mesh -> gateway: 200 (PERMISSIVE edge)"

echo "==> 4. authorization: L7 at the waypoint, L4 at ztunnel"
v1=$(inventory_ips v1 | sed -n 1p)
[ -n "$v1" ] || fail "no inventory v1 pod"
check() {   # check <sa> <expected> <description> <curl arguments>
    local sa="$1" expected="$2" what="$3"; shift 3
    local got
    got=$(as "$sa" "curl -s -o /dev/null -w '%{http_code}' -m 5 $* || true")
    [ "$got" = "$expected" ] || fail "$what: $got (expected $expected)"
    ok "$what: $got"
}
check gateway 200 "gateway GET stock (L7 allows)" "-H 'API-Version: 2' http://inventory/api/stock/ANVIL-01"
check gateway 403 "gateway POST reservation (L7 denies)" \
    "-X POST -H 'Content-Type: application/json' -d '{}' http://inventory/api/reservations"
check drill 403 "drill GET stock via the Service (L7 denies)" "-H 'API-Version: 2' http://inventory/api/stock/ANVIL-01"
check drill 200 "drill -> pod:8081 faults (L4 allows)" "http://$v1:8081/actuator/faults"
check ordering 000 "ordering -> pod:8081 (L4 denies)" "http://$v1:8081/actuator/faults"
check ordering 000 "ordering -> pod:8080, bypassing the waypoint (L4 denies)" \
    "-H 'API-Version: 2' http://$v1:8080/api/stock/ANVIL-01"

echo "==> 5. weights"
expect_versions() {   # expect_versions <v1> <v2> <expected "v1 N" or "v2 N">
    scripts/route.sh "$1" "$2" plain >/dev/null
    local seen=""
    for _ in $(seq 1 15); do
        seen=$(versions_seen 100)
        [ "$seen" = "$3" ] && break
        sleep 2
    done
    [ "$seen" = "$3" ] || fail "route $1/$2: saw '$(echo "$seen" | tr '\n' ' ')', expected '$3'"
    ok "route $1/$2: $3 of 100"
}
expect_versions 100 0 "v1 100"
expect_versions 0 100 "v2 100"
expect_versions 100 0 "v1 100"

echo "==> 6. the mesh retries (HTTPRoute retry on the waypoint)"
scripts/route.sh 100 0 resilient >/dev/null
attempts=$(k get httproute inventory -o jsonpath='{.spec.rules[0].retry.attempts}' | tr -d '\r')
[ "$attempts" = 2 ] || fail "GATE: HTTPRoute.spec.rules[].retry was dropped by the API server (attempts='$attempts'): \
the Gateway API CRDs lack the experimental retry field"
sleep 5
for ip in $(inventory_ips v1); do faults_on "$ip" 0.3 0; done
before=$(received_total)
retries_before=$(waypoint_stat 'upstream_rq_retry$')
answers=$(reserve_many 100)
after=$(received_total)
retries=$(( $(waypoint_stat 'upstream_rq_retry$') - retries_before ))
failed=$(echo "$answers" | awk '$1 !~ /^20[01]$/ {s += $2} END {printf "%d", s}')
received=$((after - before))
echo "      answers: $(echo "$answers" | tr '\n' ' ')| reached Inventory: $received"
[ "$received" -ge 115 ] || fail "GATE: only $received requests reached Inventory for 100 reservations at 30 % \
faults - the waypoint did not retry"
[ "$failed" -lt 10 ] || fail "$failed of 100 failed despite mesh retries"
[ "$retries" -gt 0 ] || fail "the waypoint's retry counter did not move (proxyStatsMatcher on the waypoint?)"
ok "100 reservations at 30 % faults: $failed failed, $received attempts reached Inventory, waypoint counted $retries retries"

echo "E2E OK"
