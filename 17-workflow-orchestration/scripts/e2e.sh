#!/usr/bin/env bash
# 17 end to end in Docker Compose: the saga of 10 as a Temporal workflow. Scenarios 1-4 of 10 (happy path, credit
# limit, out of stock -> refund, delivery fails -> release + refund), a duplicate Idempotency-Key, Delivery down
# (timeout at step delivery after 30 s; its compensation waits for Delivery to come back), a cancel while Payment
# is slow, the receipt step on seconds (receipt -> RECEIVED; none -> two reminders, CLOSED), the workflow's live
# view against the database, and the digest schedule triggered by hand.
#   17-workflow-orchestration/scripts/e2e.sh     (SKIP_BUILD=true reuses images, KEEP_STACK=true keeps the stack up)
# Needs JDK 25, Docker, curl, python3. Takes about three minutes.
# -E: the ERR trap also fires inside functions (without it a failing curl in a helper exits silently)
set -Eeuo pipefail

cd "$(dirname "$0")/.."   # 17-workflow-orchestration
PROJECT=hephaestus-17
ORDERING=http://localhost:18080
PAYMENT=http://localhost:18081
INVENTORY=http://localhost:18082
DELIVERY=http://localhost:18083
RUN="target/e2e-$(date +%Y%m%d-%H%M%S)"
# The receipt step on seconds: reminder after 10 s, the v2 second reminder at 15 s, closed after 20 s
export ORDERS_RECEIPT_REMINDER_AFTER=10s ORDERS_RECEIPT_AUTO_CLOSE_AFTER=20s ORDERS_DIGEST_OLDER_THAN=1s

ok() { echo "ok    $*"; }
fail() {
    echo "FAIL  $*" >&2
    compose logs --tail=60 ordering payment inventory delivery >&2 || true
    exit 1
}
compose() { MSYS_NO_PATHCONV=1 docker compose -f compose.yaml -p "$PROJECT" "$@"; }
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
# json <path> reads a value from stdin, e.g. json status, json history.0.entry
json() { python3 -c 'import json,sys
v=json.load(sys.stdin)
for k in sys.argv[1].split("."):
    v=v[int(k)] if isinstance(v,list) else v.get(k)
print("" if v is None else v)' "$1" | tr -d '\r'; }
cleanup() {
    if [ "${KEEP_STACK:-false}" != "true" ]; then
        compose down -v > /dev/null 2>&1 || true
    fi
}
trap cleanup EXIT
# under set -e a failing command (a curl -sf inside $(...), say) ends the run: say which one
trap 'echo "FAIL  line $LINENO: $BASH_COMMAND" >&2' ERR
mkdir -p "$RUN"

# place <customer> <sku> <quantity> [idempotency key] -> order id
place() {
    local key=()
    [ -n "${4:-}" ] && key=(-H "Idempotency-Key: $4")
    curl -sf -X POST "$ORDERING/api/orders" -H 'Content-Type: application/json' "${key[@]}" \
        -d "{\"customerId\":\"$1\",\"lines\":[{\"sku\":\"$2\",\"quantity\":$3}]}" | json id
}
order() { curl -sf "$ORDERING/api/orders/$1"; }
entries() { order "$1" | python3 -c 'import json,sys
for h in json.load(sys.stdin)["history"]: print(h["entry"])' | tr -d '\r'; }
# wait_status <order> <status> <seconds>
wait_status() {
    for _ in $(seq 1 "$3"); do
        [ "$(order "$1" | json status)" = "$2" ] && return 0
        sleep 1
    done
    fail "order $1 is $(order "$1" | json status), not $2 (reason: $(order "$1" | json reason)); history: $(entries "$1" | paste -sd '|')"
}
# wait_entry <order> <history entry> <seconds> (compensations finish after the entry that announces them)
wait_entry() {
    for _ in $(seq 1 "$3"); do
        entries "$1" | grep -qx "$2" && return 0
        sleep 1
    done
    fail "order $1 has no history entry '$2' after $3 s; history: $(entries "$1" | paste -sd '|')"
}
has_entry() { entries "$1" | grep -qx "$2"; }
admin() { curl -sf "$1/admin/$2" | json "$3"; }
# faults <service url> <fail customers JSON array> <transient failures> <delay ms>: every field is sent (Jackson 3
# rejects a missing primitive)
faults() {
    local status
    status=$(curl -s -o "$RUN/faults.json" -w '%{http_code}' -X PUT -H 'Content-Type: application/json' \
        -d "{\"failCustomers\":$2,\"transientFailures\":$3,\"delayMs\":$4}" "$1/admin/faults")
    [ "$status" = 200 ] || fail "faults $1: $status $(cat "$RUN/faults.json")"
}
heal() { for s in "$PAYMENT" "$INVENTORY" "$DELIVERY"; do curl -sf -o /dev/null -X DELETE "$s/admin/faults"; done; }
wait_ready() {
    for url in "$@"; do
        for _ in $(seq 1 90); do
            [ "$(code "$url/actuator/health/readiness")" = "200" ] && break
            sleep 2
        done
        [ "$(code "$url/actuator/health/readiness")" = "200" ] || fail "$url not ready"
    done
}

if [ "${SKIP_BUILD:-false}" != "true" ]; then
    echo "==> build (images)"
    ../mvnw -B -ntp -f pom.xml package jib:dockerBuild -DskipTests -Dspotless.check.skip=true > "$RUN/build.log" 2>&1 \
        || { tail -40 "$RUN/build.log"; fail "build"; }
fi

echo "==> stack"
compose down -v > /dev/null 2>&1 || true
compose up -d > "$RUN/up.log" 2>&1 || { cat "$RUN/up.log"; fail "compose up"; }
wait_ready "$ORDERING" "$PAYMENT" "$INVENTORY" "$DELIVERY"
ok "stack ready (Temporal UI http://localhost:18233)"

echo "==> 1 happy path"
happy=$(place alice ANVIL-01 1)
wait_status "$happy" CONFIRMED 20
[ "$(admin "$PAYMENT" "reservations/$happy" status)" = RESERVED ] || fail "happy: payment not RESERVED"
[ "$(admin "$DELIVERY" "deliveries/$happy" status)" = SCHEDULED ] || fail "happy: delivery not SCHEDULED"
[ "$(curl -sf "$ORDERING/api/orders/$happy/live" | json status)" = CONFIRMED ] || fail "happy: live view differs"
[ "$(curl -sf "$ORDERING/api/orders/$happy/live" | json step)" = receipt ] || fail "happy: live step is not receipt"
ok "CONFIRMED; payment RESERVED, delivery SCHEDULED; the workflow waits at step receipt"

echo "==> 2 credit limit (no compensation)"
bob=$(place bob ANVIL-01 1)
wait_status "$bob" REJECTED 20
[ "$(order "$bob" | json reason)" = "credit limit exceeded" ] || fail "bob: reason $(order "$bob" | json reason)"
has_entry "$bob" "payment refunded" && fail "bob: a declined payment was refunded"
ok "REJECTED: credit limit exceeded, nothing to compensate"

echo "==> 3 out of stock (refund)"
tongs=$(place alice TONGS-01 1)
wait_status "$tongs" REJECTED 20
wait_entry "$tongs" "payment refunded" 10
has_entry "$tongs" "stock released" && fail "tongs: stock was never reserved, yet released"
[ "$(admin "$PAYMENT" "reservations/$tongs" status)" = REFUNDED ] || fail "tongs: payment not REFUNDED"
ok "REJECTED: out of stock: TONGS-01, payment refunded"

echo "==> 4 delivery fails (release + refund)"
faults "$DELIVERY" '["alice"]' 0 0
nocourier=$(place alice HAMMER-01 1)
wait_status "$nocourier" REJECTED 20
wait_entry "$nocourier" "payment refunded" 10
has_entry "$nocourier" "stock released" || fail "nocourier: stock not released"
has_entry "$nocourier" "delivery cancelled" && fail "nocourier: a failed delivery was cancelled"
heal
ok "REJECTED: no courier in the region; released, refunded"

echo "==> 5 duplicate Idempotency-Key"
key="e2e-$(date +%s)"
first=$(place alice HAMMER-01 1 "$key")
second=$(place alice HAMMER-01 1 "$key")
[ "$first" = "$second" ] || fail "duplicate key: two orders $first $second"
wait_status "$first" CONFIRMED 20
ok "one order for one key"

echo "==> 6 Delivery down (timeout at step delivery; compensation waits for Delivery)"
compose stop delivery > /dev/null
down=$(place alice HAMMER-01 1)
wait_entry "$down" "timeout at step delivery" 50
[ "$(order "$down" | json status)" = PENDING ] || fail "down: status before the compensation finished"
compose start delivery > /dev/null
wait_ready "$DELIVERY"
wait_status "$down" REJECTED 60
for e in "delivery cancelled" "stock released" "payment refunded"; do has_entry "$down" "$e" || fail "down: no '$e'"; done
ok "REJECTED: timeout at step delivery; cancel, release, refund once Delivery was back"

echo "==> 7 cancel while Payment is slow"
faults "$PAYMENT" '[]' 0 6000
slow=$(place alice HAMMER-01 1)
sleep 2
[ "$(code -X POST -H 'Content-Type: application/json' -d '{"reason":"changed my mind"}' "$ORDERING/api/orders/$slow/cancel")" = 202 ] \
    || fail "cancel: not accepted"
wait_status "$slow" CANCELLED 30
[ "$(order "$slow" | json reason)" = "cancelled: changed my mind" ] || fail "cancel: reason $(order "$slow" | json reason)"
heal
wait_entry "$slow" "payment refunded" 20
for _ in $(seq 1 20); do [ "$(admin "$PAYMENT" "reservations/$slow" status)" = REFUNDED ] && break; sleep 1; done
[ "$(admin "$PAYMENT" "reservations/$slow" status)" = REFUNDED ] || fail "cancel: payment left $(admin "$PAYMENT" "reservations/$slow" status)"
ok "CANCELLED while the payment was in flight; refunded"

echo "==> 8 receipt step on seconds"
# A fresh order: the one of scenario 1 was closed by its 20 s timer long ago
[ "$(order "$happy" | json status)" = CLOSED ] || fail "happy: not CLOSED after its 20 s ($(order "$happy" | json status))"
got=$(place alice HAMMER-01 1)
wait_status "$got" CONFIRMED 20
[ "$(code -X POST "$ORDERING/api/orders/$got/receipt")" = 202 ] || fail "receipt: not accepted"
wait_status "$got" RECEIVED 10
[ "$(curl -sf "$ORDERING/api/orders/$got/live" | json status)" = RECEIVED ] || fail "receipt: live view of the closed workflow"
ok "RECEIVED; the closed workflow still answers its query"
quiet=$(place alice HAMMER-01 1)
wait_status "$quiet" CONFIRMED 20
wait_entry "$quiet" "reminder 1 sent" 15
wait_entry "$quiet" "reminder 2 sent" 10
wait_status "$quiet" CLOSED 15
ok "no receipt: reminders at 10 s and 15 s, CLOSED at 20 s"

echo "==> 9 digest schedule"
before=$(curl -sf "$ORDERING/admin/digests" | python3 -c 'import json,sys; print(len(json.load(sys.stdin)))' | tr -d '\r')
[ "$(code -X POST "$ORDERING/admin/digests/trigger")" = 202 ] || fail "digest: trigger not accepted"
for _ in $(seq 1 20); do
    now=$(curl -sf "$ORDERING/admin/digests" | python3 -c 'import json,sys; print(len(json.load(sys.stdin)))' | tr -d '\r')
    [ "$now" -gt "$before" ] && break
    sleep 1
done
[ "$now" -gt "$before" ] || fail "digest: no new row"
ok "schedule orders-digest triggered: a new digest row"

for id in "$happy" "$got" "$bob" "$tongs" "$nocourier" "$down" "$slow" "$quiet"; do
    echo "    $id: $(order "$id" | json status) | $(entries "$id" | paste -sd '|')"
done | tee "$RUN/orders.txt"
echo "E2E OK"
