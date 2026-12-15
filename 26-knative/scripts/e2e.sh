#!/usr/bin/env bash
# The life cycle of 26 on kind (after platform/bootstrap.sh knative <branch> and scripts/deploy-local.sh):
#   a catalog at zero answers its first request (cold start, printed) and the next one warm;
#   a burst of concurrent requests scales a catalog out, and it goes back to zero;
#   revisions: v2 of catalog-rev gets ~20 % of the traffic and its own tag route;
#   an event to the Broker wakes forge-inspector from zero (a pod created after the send logs the event id).
#   26-knative/scripts/e2e.sh        (~8-12 min; needs kubectl, curl)
set -euo pipefail
cd "$(dirname "$0")/.."   # 26-knative
source scripts/lib.sh
cleanup() { k delete "$KSVC" catalog-rev --ignore-not-found --wait=false >/dev/null 2>&1 || true; }
trap cleanup EXIT

echo "==> cold and warm start"
for s in catalog-jvm catalog-native; do
    wait_zero "$s" 300
    read -r status cold <<<"$(timed_get "$s.$DOMAIN" /api/categories)"
    [ "$status" = 200 ] || fail "$s: first request from zero answered $status"
    read -r status warm <<<"$(timed_get "$s.$DOMAIN" /api/categories)"
    [ "$status" = 200 ] || fail "$s: second request answered $status"
    ok "$s from zero: ${cold} s, then warm: ${warm} s"
    awk -v c="$cold" -v w="$warm" 'BEGIN { exit !(w < c) }' || fail "$s: the warm request was not faster"
done

echo "==> burst: scale out, then back to zero"
host="catalog-native.$DOMAIN"
end=$(( $(now) + 25 ))
for _ in $(seq 1 40); do
    ( while [ "$(now)" -lt "$end" ]; do curl -s -o /dev/null -m 30 -H "Host: $host" "$INGRESS/api/categories" || true; done ) &
done
peak=0
while [ "$(now)" -lt "$end" ]; do
    n=$(pods_of catalog-native); [ "$n" -gt "$peak" ] && peak=$n
    sleep 2
done
wait
[ "$peak" -gt 1 ] || fail "40 concurrent clients did not scale catalog-native beyond 1 pod (peak $peak)"
ok "40 concurrent clients: up to $peak pods (target 10 per pod)"
started=$(now)
wait_zero catalog-native 300
ok "back to zero $(( $(now) - started )) s after the burst"

echo "==> revisions: 80/20 and a tag route"
k apply -f revisions/v1.yaml >/dev/null
wait_ready catalog-rev 300
k apply -f revisions/v2.yaml >/dev/null
deadline=$(( $(now) + 300 ))
until [ "$(k get "$KSVC" catalog-rev -o jsonpath='{.status.traffic[?(@.tag=="candidate")].revisionName}' 2>/dev/null)" = catalog-rev-v2 ] \
    && [ "$(k get "$KSVC" catalog-rev -o jsonpath='{.status.conditions[?(@.type=="Ready")].status}')" = True ]; do
    [ "$(now)" -lt "$deadline" ] || fail "catalog-rev v2 not Ready with tag candidate"
    sleep 5
done
v2=0
for _ in $(seq 1 100); do
    curl -s -m 60 -H "Host: catalog-rev.$DOMAIN" "$INGRESS/actuator/info" | grep -q '"revision":"v2"' && v2=$((v2 + 1))
done
[ "$v2" -ge 10 ] && [ "$v2" -le 30 ] || fail "v2 got $v2 of 100 requests, expected 10-30"
ok "v2 got $v2 of 100 requests (20 % configured)"
curl -s -m 60 -H "Host: candidate-catalog-rev.$DOMAIN" "$INGRESS/actuator/info" | grep -q '"revision":"v2"' \
    || fail "the tag route candidate-catalog-rev does not answer with v2"
ok "candidate-catalog-rev.$DOMAIN answers with v2 only"

echo "==> an event wakes the function"
wait_zero forge-inspector 300
broker=$(k get brokers.eventing.knative.dev default -o jsonpath='{.status.address.url}')
id="e2e-$(now)"
sent=$(date -u +%Y-%m-%dT%H:%M:%SZ)
k run "send-$id" --rm -i --restart=Never --quiet --image=curlimages/curl:8.11.1 -- \
    curl -s -o /dev/null -w '%{http_code}' -X POST "$broker" \
    -H 'ce-specversion: 1.0' -H "ce-id: $id" -H 'ce-source: /hephaestus/e2e' \
    -H 'ce-type: de.ibikus.hephaestus.forge.maintenance' -H 'content-type: text/plain' -d 'furnace-7' \
    | grep -q 202 || fail "the Broker did not accept the event"
deadline=$(( $(now) + 180 ))
until k logs -l serving.knative.dev/service=forge-inspector -c inspector --tail=50 2>/dev/null | grep -q "inspected id=$id"; do
    [ "$(now)" -lt "$deadline" ] || fail "forge-inspector did not log event $id"
    sleep 3
done
created=$(k get pods -l serving.knative.dev/service=forge-inspector -o jsonpath='{.items[0].metadata.creationTimestamp}')
[[ "$created" > "$sent" || "$created" == "$sent" ]] || fail "the pod ($created) is older than the event ($sent): it did not wake from zero"
ok "event $id: forge-inspector woke from zero (pod created $created, event sent $sent) and logged it"
echo "E2E OK"
