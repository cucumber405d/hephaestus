#!/usr/bin/env bash
# 17 on kind, through the Envoy Gateway: an order runs the saga on the Temporal server of the cluster (CONFIRMED),
# the workflow answers its query, the receipt signal ends it (RECEIVED); the Temporal UI answers.
#   17-workflow-orchestration/scripts/live.sh          (after scripts/deploy-local.sh or the Argo apps)
# Env: GATEWAY (127.0.0.1).
set -euo pipefail

GATEWAY="${GATEWAY:-127.0.0.1}"
HOST=wf.localtest.me
ok() { echo "ok    $*"; }
fail() { echo "FAIL  $*" >&2; exit 1; }
api() { curl -sf -H "Host: $HOST" "$@"; }
json() { python3 -c 'import json,sys
v=json.load(sys.stdin)
print("" if v.get(sys.argv[1]) is None else v[sys.argv[1]])' "$1" | tr -d '\r'; }
# wait_status <order> <status> <seconds>
wait_status() {
    for _ in $(seq 1 "$3"); do
        [ "$(api "http://$GATEWAY/api/orders/$1" | json status)" = "$2" ] && return 0
        sleep 1
    done
    fail "order $1 is $(api "http://$GATEWAY/api/orders/$1" | json status), not $2"
}

id=$(api -X POST "http://$GATEWAY/api/orders" -H 'Content-Type: application/json' \
    -d '{"customerId":"alice","lines":[{"sku":"HAMMER-01","quantity":1}]}' | json id)
[ -n "$id" ] || fail "order not placed"
wait_status "$id" CONFIRMED 60
ok "order $id CONFIRMED by the saga on Temporal"

[ "$(api "http://$GATEWAY/api/orders/$id/live" | json step)" = "receipt" ] || fail "the workflow is not waiting for the receipt"
ok "the workflow waits for the receipt (query)"

api -X POST "http://$GATEWAY/api/orders/$id/receipt" > /dev/null || fail "receipt not accepted"
wait_status "$id" RECEIVED 30
ok "order $id RECEIVED (signal)"

[ "$(curl -s -o /dev/null -w '%{http_code}' -H 'Host: temporal.localtest.me' "http://$GATEWAY/")" = "200" ] \
    || fail "Temporal UI not reachable"
ok "Temporal UI at http://temporal.localtest.me"
echo "LIVE OK"
