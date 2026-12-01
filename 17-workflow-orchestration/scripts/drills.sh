#!/usr/bin/env bash
# Drills of the order workflow on Temporal, each on a fresh Compose stack (images from scripts/e2e.sh or BUILD=true).
#   drills.sh <1..6|all>
# 1 kill -9 Ordering (worker and REST) while orders flow and sagas are open -> every saga ends, consistently
# 2 Payment down 10 s -> those orders wait and end CONFIRMED; Delivery down 60 s -> REJECTED: timeout at step delivery,
#   compensations finish once Delivery is back
# 3 restart the Temporal server while orders flow and sagas are open -> every saga ends (SQLite keeps them)
# 4 the receipt step on seconds: a third confirmed at once, a third after the reminder, a third closed unconfirmed
# 5 300 orders at 5/s -> latency from placing to CONFIRMED, p50/p95
# 6 live upgrade: v1 workflows waiting for the receipt survive the switch to v2 (getVersion: one reminder for them,
#   two for new ones); the same change without getVersion silently changes running workflows and breaks replay
# Every drill ends with the reconciliation (scripts/reconcile.sh). A drill whose failure did not happen fails as
# NOT STAGED. Results: target/drills/results.md.
set -Eeuo pipefail

cd "$(dirname "$0")/.."   # 17-workflow-orchestration
DRILL="${1:?drill 1..6|all}"
PROJECT=hephaestus-17
ORDERING=http://localhost:18080
PAYMENT=http://localhost:18081
DELIVERY=http://localhost:18083
RESULTS=target/drills/results.md
# Orders whose workflow start failed (Temporal down) are started by the rescuer within seconds here
export ORDERS_RESCUE_INTERVAL=5s ORDERS_RESCUE_STALE_AFTER=10s

compose() { MSYS_NO_PATHCONV=1 docker compose -f compose.yaml -p "$PROJECT" "$@"; }
# the status code, 000 when curl itself failed (never an exit under set -e)
code() { curl -s -o /dev/null -w '%{http_code}' "$@" || true; }
sql() { compose exec -T postgres psql -U "$1" -d "$1" -Atc "$2" | tr -d '\r'; }
temporal() { compose exec -T temporal temporal "$@" --address localhost:7233 2>&1 | tr -d '\r'; }

mkdir -p target/drills
[ -f "$RESULTS" ] || printf '| drill | precondition | outcome | reconciliation | latency p50/p95 |\n|---|---|---|---|---|\n' > "$RESULTS"

if [ "${BUILD:-false}" = "true" ]; then
    ../mvnw -B -ntp -f pom.xml package jib:dockerBuild -DskipTests -Dspotless.check.skip=true -q
fi

wait_ready() {
    for url in "$@"; do
        for _ in $(seq 1 90); do [ "$(code "$url/actuator/health/readiness")" = "200" ] && break; sleep 2; done
        [ "$(code "$url/actuator/health/readiness")" = "200" ] || { echo "$url not ready" >&2; return 1; }
    done
}

start_stack() {
    compose down -v > /dev/null 2>&1 || true
    compose up -d --wait > "$RUN/compose.log" 2>&1 || { cat "$RUN/compose.log"; exit 1; }
    wait_ready "$ORDERING" "$PAYMENT" http://localhost:18082 "$DELIVERY"
    # enough stock and credit for hundreds of orders: the drills are about failures, not refusals
    sql inventory "update stock_item set on_hand = 100000" > /dev/null
    sql payment "update account set credit_limit = 100000000" > /dev/null
}

faults() {
    [ "$(code -X PUT -H 'Content-Type: application/json' \
        -d "{\"failCustomers\":[],\"transientFailures\":0,\"delayMs\":$2}" "$1/admin/faults")" = 200 ] \
        || { echo "faults $1 not set" >&2; return 1; }
}

# orders <seconds> | orders_n <count>: HAMMER-01 x1 for alice every 200 ms; ids to $RUN/orders.txt
place_one() {
    local id
    id=$(curl -s -m 5 -X POST "$ORDERING/api/orders" -H 'Content-Type: application/json' \
        -d '{"customerId":"alice","lines":[{"sku":"HAMMER-01","quantity":1}]}' 2> /dev/null \
        | sed -n 's/.*"id":"\([0-9a-f-]*\)".*/\1/p' || true)
    # one id per line: the response has no trailing newline
    if [ -n "$id" ]; then printf '%s\n' "$id" >> "$RUN/${1:-orders}.txt"; fi
    echo "$id"
}
orders() { local end=$((SECONDS + $1)); while [ $SECONDS -lt $end ]; do place_one > /dev/null; sleep 0.2; done; }
orders_n() { for _ in $(seq 1 "$1"); do place_one "${2:-orders}" > /dev/null; sleep 0.2; done; }

in_list() { sed "s/.*/'&'/" "$1" | paste -sd, -; }
# count <file> <status>: orders of the file with that status
count() {
    local ids
    ids=$(in_list "$1")
    [ -n "$ids" ] || { echo 0; return; }
    sql ordering "select count(*) from purchase_order where status = '$2' and id in ($ids)"
}
# entries <file> <entry>: orders of the file with that history entry
with_entry() {
    local ids
    ids=$(in_list "$1")
    [ -n "$ids" ] || { echo 0; return; }
    sql ordering "select count(distinct order_id) from order_history where entry = '$2' and order_id in ($ids)"
}
# wait_count <seconds> <expected> <command...>: until the command prints the expected number
wait_count() {
    local seconds="$1" want="$2"
    shift 2
    for _ in $(seq 1 "$seconds"); do [ "$("$@")" = "$want" ] && return 0; sleep 1; done
    echo "waited ${seconds}s: '$*' is $("$@"), not $want" >&2
    return 1
}
lines() { grep -c . "$1" || true; }

reconcile_ok() {
    scripts/reconcile.sh "$RUN/orders.txt" > "$RUN/reconcile.txt" || { cat "$RUN/reconcile.txt" >&2; return 1; }
    ! grep -q '^orders=0 ' "$RUN/reconcile.txt" || { echo "no order to reconcile" >&2; return 1; }
}
reconciled() { head -1 "$RUN/reconcile.txt" | tr -d '\r'; }
# latency from placing to the "order confirmed" entry
latency() {
    sql ordering "select extract(epoch from (h.at - o.created_at)) * 1000 from purchase_order o
        join order_history h on h.order_id = o.id and h.entry = 'order confirmed'
        where o.id in ($(in_list "$RUN/orders.txt"))" > "$RUN/latency.txt"
    python3 - "$RUN/latency.txt" <<'PY' | tr -d '\r'
import statistics, sys
ms = sorted(float(v) for v in open(sys.argv[1]).read().split())
if not ms:
    print("no latency measured (n=0)")
    sys.exit(0)
q = statistics.quantiles(ms, n=100) if len(ms) > 1 else ms * 100
print(f"{q[49]:.0f} / {q[94]:.0f} ms (n={len(ms)})")
PY
}

on_exit() {
    local status=$?
    if [ "$status" -ne 0 ] && [ -n "${RUN:-}" ] && [ -d "$RUN" ]; then
        compose ps -a > "$RUN/ps.txt" 2>&1 || true
        compose logs --no-color --tail=400 ordering payment inventory delivery temporal > "$RUN/logs.txt" 2>&1 || true
        temporal workflow list --limit 100 > "$RUN/workflows.txt" || true
        for t in purchase_order order_history; do
            compose exec -T postgres psql -U ordering -d ordering -c "copy (select * from $t) to stdout with csv header" \
                > "$RUN/ordering.$t.csv" 2>&1 || true
        done
        for s in payment:payment_reservation inventory:stock_reservation delivery:delivery; do
            compose exec -T postgres psql -U "${s%%:*}" -d "${s%%:*}" \
                -c "copy (select * from ${s#*:}) to stdout with csv header" > "$RUN/${s%%:*}.${s#*:}.csv" 2>&1 || true
        done
        echo "drill failed, evidence in $RUN" >&2
    fi
}
trap on_exit EXIT
trap 'echo "failed at line $LINENO: $BASH_COMMAND" >&2' ERR

not_staged() { echo "NOT STAGED: drill $1: $2" >&2; exit 1; }
row() { printf '| %s | %s | %s | %s | %s |\n' "$@" | tee -a "$RESULTS"; }
# open sagas: orders still PENDING (their workflow is between the steps)
open_sagas() { count "$RUN/orders.txt" PENDING; }

# switch <ordering image tag>: replace the Ordering container (its workflow cache goes with it: the next task of
# every workflow is replayed from history on the new code)
switch() {
    export ORDERING_TAG="$1"
    compose up -d --wait ordering > "$RUN/switch-$1.log" 2>&1 || { cat "$RUN/switch-$1.log"; exit 1; }
    wait_ready "$ORDERING"
}
# variant images of Ordering for drill 6: the same source, built with -Dwf.variant
variant_image() {
    if [ "${BUILD:-false}" = "true" ] || ! docker image inspect "hephaestus/wf-ordering:jib-$1" > /dev/null 2>&1; then
        ../mvnw -B -ntp -q -f pom.xml -pl ordering package jib:dockerBuild -DskipTests -Dspotless.check.skip=true \
            -Dwf.variant="$1" -Djib.to.image="hephaestus/wf-ordering:jib-$1" > "$RUN/build-$1.log" 2>&1 \
            || { tail -40 "$RUN/build-$1.log"; exit 1; }
    fi
}

drill() {
    local n="$1"
    RUN="target/drills/$(date +%Y%m%d-%H%M%S)-$n"
    mkdir -p "$RUN"
    : > "$RUN/orders.txt"
    echo "==> drill $n"
    case "$n" in
        1)
            start_stack
            # slow payments keep sagas open long enough to be caught by the kill
            faults "$PAYMENT" 1000
            orders 20 &
            flow=$!
            sleep 6
            open=$(open_sagas)
            compose kill -s SIGKILL ordering > /dev/null
            sleep 3
            compose start ordering > /dev/null
            wait "$flow"
            wait_ready "$ORDERING"
            faults "$PAYMENT" 0
            [ "$open" -gt 0 ] || not_staged 1 "no saga open at the kill"
            reconcile_ok
            row 1 "kill -9 Ordering, $open sagas open, orders flowing" "every saga ended" "$(reconciled)" -
            ;;
        2)
            start_stack
            compose stop payment > /dev/null
            orders_n 10 waiting
            sleep 5
            [ "$(count "$RUN/waiting.txt" PENDING)" -gt 0 ] || not_staged 2 "no order waits for Payment"
            compose start payment > /dev/null
            wait_ready "$PAYMENT"
            wait_count 60 "$(lines "$RUN/waiting.txt")" count "$RUN/waiting.txt" CONFIRMED
            compose stop delivery > /dev/null
            orders_n 5 late
            sleep 60
            timedout=$(with_entry "$RUN/late.txt" "timeout at step delivery")
            [ "$timedout" -gt 0 ] || not_staged 2 "no step timed out while Delivery was down"
            compose start delivery > /dev/null
            wait_ready "$DELIVERY"
            wait_count 60 "$(lines "$RUN/late.txt")" count "$RUN/late.txt" REJECTED
            cat "$RUN/waiting.txt" "$RUN/late.txt" > "$RUN/orders.txt"
            reconcile_ok
            row 2 "Payment down 10 s, then Delivery down 60 s" \
                "$(lines "$RUN/waiting.txt") waited and CONFIRMED; $timedout timed out at delivery, REJECTED after compensation" \
                "$(reconciled)" -
            ;;
        3)
            start_stack
            faults "$PAYMENT" 1000
            orders 20 &
            flow=$!
            sleep 6
            open=$(open_sagas)
            compose restart temporal > /dev/null
            wait "$flow"
            faults "$PAYMENT" 0
            [ "$open" -gt 0 ] || not_staged 3 "no saga open at the restart"
            reconcile_ok
            row 3 "restart of the Temporal server, $open sagas open, orders flowing" \
                "every saga ended (orders placed while it was down: rescuer)" "$(reconciled)" -
            ;;
        4)
            export ORDERS_RECEIPT_REMINDER_AFTER=10s ORDERS_RECEIPT_AUTO_CLOSE_AFTER=20s
            start_stack
            orders_n 3 at-once
            orders_n 3 reminded
            orders_n 3 silent
            cat "$RUN/at-once.txt" "$RUN/reminded.txt" "$RUN/silent.txt" > "$RUN/orders.txt"
            wait_count 30 9 count "$RUN/orders.txt" CONFIRMED
            while read -r id; do code -X POST "$ORDERING/api/orders/$id/receipt" > /dev/null; done < "$RUN/at-once.txt"
            wait_count 20 3 with_entry "$RUN/reminded.txt" "reminder 1 sent"
            while read -r id; do code -X POST "$ORDERING/api/orders/$id/receipt" > /dev/null; done < "$RUN/reminded.txt"
            wait_count 20 6 count "$RUN/orders.txt" RECEIVED
            wait_count 30 3 count "$RUN/silent.txt" CLOSED
            [ "$(with_entry "$RUN/at-once.txt" "reminder 1 sent")" = 0 ] || { echo "a prompt receipt was reminded" >&2; exit 1; }
            [ "$(with_entry "$RUN/silent.txt" "reminder 2 sent")" = 3 ] || { echo "closed without the 2nd reminder" >&2; exit 1; }
            reconcile_ok
            unset ORDERS_RECEIPT_REMINDER_AFTER ORDERS_RECEIPT_AUTO_CLOSE_AFTER
            row 4 "reminder 10 s, close 20 s; 9 confirmed orders" \
                "3 RECEIVED at once, 3 RECEIVED after a reminder, 3 CLOSED after two" "$(reconciled)" -
            ;;
        5)
            start_stack
            orders_n 300
            reconcile_ok
            row 5 "300 orders at 5/s" "-" "$(reconciled)" "$(latency)"
            ;;
        6)
            variant_image v1
            variant_image unsafe
            # minutes, not days: reminder after 20 s, (v2) second one at 30 s, closed after 40 s
            export ORDERS_RECEIPT_REMINDER_AFTER=20s ORDERS_RECEIPT_AUTO_CLOSE_AFTER=40s
            export ORDERING_TAG=jib-v1
            start_stack
            # a) v1 workflows past the first reminder, then v2: they keep the v1 path (no version marker in their
            #    history), new ones get the second reminder
            orders_n 10 old
            wait_count 40 10 with_entry "$RUN/old.txt" "reminder 1 sent"
            switch jib
            orders_n 10 new
            wait_count 60 10 count "$RUN/old.txt" CLOSED
            wait_count 60 10 count "$RUN/new.txt" CLOSED
            old_second=$(with_entry "$RUN/old.txt" "reminder 2 sent")
            new_second=$(with_entry "$RUN/new.txt" "reminder 2 sent")
            [ "$old_second" = 0 ] || { echo "$old_second v1 workflows got the v2 reminder" >&2; exit 1; }
            [ "$new_second" = 10 ] || { echo "only $new_second v2 workflows got the second reminder" >&2; exit 1; }
            # b) the same change without getVersion: v1 workflows waiting at the close timer take the new path
            #    silently; replaying a finished v1 history (a query) fails; back on v2 their history no longer
            #    matches any code: the workflow task fails as non-deterministic
            switch jib-v1
            orders_n 5 victims
            wait_count 40 5 with_entry "$RUN/victims.txt" "reminder 1 sent"
            switch jib-unsafe
            wait_count 40 5 with_entry "$RUN/victims.txt" "reminder 2 sent" \
                || not_staged 6 "the unsafe code did not change the running v1 workflows"
            temporal workflow query --workflow-id "order-$(head -1 "$RUN/old.txt")" --type live > "$RUN/query-unsafe.txt" || true
            grep -qi 'nondetermin' "$RUN/query-unsafe.txt" || not_staged 6 "replaying a finished v1 workflow did not fail"
            switch jib
            victim="order-$(head -1 "$RUN/victims.txt")"
            for _ in $(seq 1 40); do
                temporal workflow show --workflow-id "$victim" > "$RUN/victim-history.txt" || true
                grep -q 'WorkflowTaskFailed' "$RUN/victim-history.txt" && break
                sleep 1
            done
            grep -q 'WorkflowTaskFailed' "$RUN/victim-history.txt" || not_staged 6 "no workflow task failure after the rollback"
            cat "$RUN/old.txt" "$RUN/new.txt" "$RUN/victims.txt" > "$RUN/orders.txt"
            reconcile_ok
            unset ORDERS_RECEIPT_REMINDER_AFTER ORDERS_RECEIPT_AUTO_CLOSE_AFTER ORDERING_TAG
            row 6 "10 v1 workflows past the reminder -> v2; 5 v1 workflows -> unsafe -> v2" \
                "v1: one reminder, v2: two; unsafe: running v1 workflows reminded twice, finished v1 history fails replay, rollback -> WorkflowTaskFailed (needs a reset)" \
                "$(reconciled)" -
            ;;
        *) echo "unknown drill $n" >&2 && exit 64 ;;
    esac
    compose down -v > /dev/null 2>&1 || true
}

if [ "$DRILL" = "all" ]; then
    for n in 1 2 3 4 5 6; do drill "$n"; done
else
    drill "$DRILL"
fi
echo "DRILLS OK — $RESULTS"
