#!/usr/bin/env bash
# End-to-end checks of 20 on kind, after scripts/deploy-local.sh, under orders from k6 at 10/s:
#   1 the API through the ingress, Rollouts Healthy, the route at 100 % stable
#   2 the metrics are there: Prometheus scrapes the waypoint and sees Inventory requests by Service
#   3 a good Inventory release (v2) walks 10 -> 30 -> 60 % with analysis and becomes stable
#   4 a bad release (v3, 30 % 503 on the canary pods) is aborted by the analysis, traffic back on v2
#   5 an Ordering blue-green release passes the preview Job and switches the active Service
#   6 30 % 503 on every Inventory pod fires the page burn-rate alert at alert-sink, and it resolves (E2E_ALERT=false
#     skips this one, about 10 minutes)
# On exit: faults reset, load stopped, both Rollouts promoted back to the manifests (v1, no release mark).
#   20-progressive-delivery/scripts/e2e.sh
set -Eeuo pipefail
cd "$(dirname "$0")/.."   # 20-progressive-delivery
source scripts/lib.sh
OUT="target/e2e"
mkdir -p "$OUT"
trap 'echo "FAIL  line $LINENO: $BASH_COMMAND" >&2' ERR
cleanup() {
    k6_stop e2e
    faults_reset_all
    set_inventory_version v1 2>/dev/null || true
    set_ordering_mark "" 2>/dev/null || true
    settle inventory >/dev/null 2>&1 || true
    settle ordering >/dev/null 2>&1 || true
}
trap cleanup EXIT

prom() {   # prom <PromQL>: the first value of an instant query (empty when none), through the API server's service proxy
    local q
    q=$(python3 -c 'import sys, urllib.parse; print(urllib.parse.quote(sys.argv[1], safe=""))' "$1" | tr -d '\r')
    MSYS_NO_PATHCONV=1 kubectl get --raw \
        "/api/v1/namespaces/monitoring/services/kube-prometheus-stack-prometheus:http-web/proxy/api/v1/query?query=$q" \
        | python3 -c 'import json, sys; r = json.load(sys.stdin)["data"]["result"]; print(r[0]["value"][1] if r else "")' | tr -d '\r'
}

echo "==> probes and load"
for sa in gateway drill; do probe "$sa"; done
k6_start e2e 40m 10 "$OUT/k6.log"
ok "probe pods as gateway, drill; k6 orders at 10/s"

echo "==> 1. API, Rollouts, route"
[ "$(code -H 'API-Version: 2' "$INGRESS/api/stock/ANVIL-01")" = 200 ] || fail "stock"
[ "$(code "$INGRESS/api/orders/availability/BULK-01")" = 200 ] || fail "availability (Ordering -> Inventory)"
[ "$(code -H 'Content-Type: application/json' -d '{"lines":[{"sku":"BULK-01","quantity":1}]}' "$INGRESS/api/orders")" = 201 ] \
    || fail "order"
for r in inventory ordering; do [ "$(rollout_field "$r" phase)" = Healthy ] || fail "$r not Healthy"; done
[ "$(route_weights)" = "inventory-stable=100 inventory-canary=0" ] || fail "route: $(route_weights)"
ok "stock 200, availability 200, order 201; Rollouts Healthy; route 100 % stable"

echo "==> 2. SLI source"
sleep 45
requests=$(prom 'sum(increase(istio_requests_total{reporter="waypoint",destination_service_namespace="hephaestus-20",destination_service_name=~"inventory.*"}[1m]))')
[ -n "$requests" ] && python3 -c "import sys; sys.exit(0 if float('$requests') > 100 else 1)" \
    || fail "Prometheus sees no Inventory requests from the waypoint (got '$requests'): PodMonitor or metric labels"
by_service=$(prom 'count(count by (destination_service_name) (istio_requests_total{reporter="waypoint",destination_service_namespace="hephaestus-20",destination_service_name=~"inventory.*"}))')
ok "waypoint metrics in Prometheus: $requests Inventory requests in 1 min, labelled with $by_service Service name(s)"

echo "==> 3. good release v2"
set_inventory_version v2
deadline=$(( $(now) + 900 )); seen=""
while [ "$(now)" -lt "$deadline" ]; do
    w=$(route_weights | sed -n 's/.*inventory-canary=\([0-9]*\).*/\1/p')
    case " $seen " in *" $w "*) ;; *) seen="$seen $w" ;; esac
    phase=$(rollout_field inventory phase)
    [ "$phase" != Degraded ] || fail "good release aborted: $(rollout_field inventory message)"
    if [ "$phase" = Healthy ] && [ "$(rollout_field inventory stableRS)" = "$(rollout_field inventory currentPodHash)" ]; then break; fi
    sleep 5
done
wait_phase inventory Healthy 5 || fail "good release not Healthy in 15 min"
for want in 10 30 60; do case " $seen " in *" $want "*) ;; *) fail "canary weight $want never seen (seen:$seen)" ;; esac; done
[ "$(route_weights)" = "inventory-stable=100 inventory-canary=0" ] || fail "route after release: $(route_weights)"
[ "$(versions_seen 20)" = "v2 20" ] || fail "after release: $(versions_seen 20)"
runs=$(k get analysisrun -o jsonpath='{range .items[*]}{.status.phase}{"\n"}{end}' | grep -c Successful || true)
ok "v2 stable; canary weights seen:$seen; $runs successful analysis runs"

echo "==> 4. bad release v3"
set_inventory_version v3
deadline=$(( $(now) + 300 ))
until [ "$(canary_ready_count)" -ge 1 ]; do [ "$(now)" -lt "$deadline" ] || fail "no Ready canary pod"; sleep 3; done
started=$(now)
for ip in $(inventory_ips canary); do faults_on "$ip" 0.3 0; done
wait_phase inventory Degraded 420 || fail "bad release not aborted in 7 min"
aborted=$(( $(now) - started ))
[ "$(rollout_field inventory abort)" = true ] || fail "Degraded but not aborted"
for _ in $(seq 1 12); do [ "$(route_weights)" = "inventory-stable=100 inventory-canary=0" ] && break; sleep 5; done
[ "$(route_weights)" = "inventory-stable=100 inventory-canary=0" ] || fail "route after abort: $(route_weights)"
[ "$(versions_seen 20)" = "v2 20" ] || fail "after abort: $(versions_seen 20)"
ok "v3 aborted ${aborted}s after the faults; route 100 % stable, v2 answers"
set_inventory_version v2
settle inventory || fail "back to v2"
faults_reset_all

echo "==> 5. blue-green Ordering"
before=$(k get svc ordering -o 'jsonpath={.spec.selector.rollouts-pod-template-hash}')
set_ordering_mark "e2e-$(now)"
wait_phase ordering Healthy 600 || fail "blue-green release not Healthy in 10 min"
after=$(k get svc ordering -o 'jsonpath={.spec.selector.rollouts-pod-template-hash}')
[ -n "$after" ] && [ "$after" != "$before" ] || fail "active Service did not switch ($before -> $after)"
pre=$(k get analysisrun --sort-by=.metadata.creationTimestamp \
    -o jsonpath='{range .items[*]}{.metadata.name} {.status.phase}{"\n"}{end}' | grep '^ordering-' | tail -1)
case "$pre" in *Successful) ;; *) fail "preview analysis: '$pre'" ;; esac
[ "$(code "$INGRESS/api/orders/availability/BULK-01")" = 200 ] || fail "availability after the switch"
ok "preview Job passed ($pre), active Service $before -> $after"

if [ "${E2E_ALERT:-true}" = true ]; then
    echo "==> 6. burn-rate alert"
    # The bad canary (3 % of all requests failing) can touch the slow page window (burn 6 = 3 %): start from a quiet
    # alert, or Alertmanager would not notify a group that is already firing
    deadline=$(( $(now) + 900 ))
    until [ -z "$(prom 'ALERTS{alertname="InventoryAvailability",sloth_severity="page"}')" ]; do
        [ "$(now)" -lt "$deadline" ] || fail "page alert still active from earlier steps"; sleep 15
    done
    started=$(now)
    for ip in $(inventory_ips); do faults_on "$ip" 0.3 0; done
    deadline=$(( started + 600 ))
    until sink_seen $(( $(now) - started + 5 )) firing; do [ "$(now)" -lt "$deadline" ] || fail "no page alert in 10 min"; sleep 10; done
    fired=$(( $(now) - started ))
    faults_reset_all
    reset=$(now)
    deadline=$(( reset + 600 ))
    until sink_seen $(( $(now) - reset + 5 )) resolved; do [ "$(now)" -lt "$deadline" ] || fail "alert not resolved in 10 min"; sleep 10; done
    ok "page alert at alert-sink ${fired}s after 30 % 503 on every pod, resolved $(( $(now) - reset ))s after the reset"
else
    echo "==> 6. burn-rate alert skipped (E2E_ALERT=false)"
fi

echo "E2E OK"
