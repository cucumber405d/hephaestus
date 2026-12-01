#!/usr/bin/env bash
# reconcile.sh on canned query results (RECONCILE_FAKE_DIR: "<order id> <status>" per service) — no Docker needed.
set -euo pipefail

SCRIPTS="$(cd "$(dirname "$0")/.." && pwd)"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
A=11111111-1111-4111-8111-111111111111
B=22222222-2222-4222-8222-222222222222
C=33333333-3333-4333-8333-333333333333
failures=0

# case_ <name> <exit> <pending> <inconsistent> <orders> <ordering> <payment> <inventory> <delivery>
# (rows as "id:status" words)
case_() {
    local name="$1" want_exit="$2" want_pending="$3" want_inconsistent="$4" out code
    printf '%s\n' $5 > "$TMP/orders.txt"
    for pair in ordering:"$6" payment:"$7" inventory:"$8" delivery:"$9"; do
        printf '%s\n' ${pair#*:} | tr ':' ' ' > "$TMP/${pair%%:*}.txt"
    done
    set +e
    out=$(RECONCILE_FAKE_DIR="$TMP" "$SCRIPTS/reconcile.sh" "$TMP/orders.txt")
    code=$?
    set -e
    if [[ $code -eq $want_exit && "$out" == *"pending=$want_pending inconsistent=$want_inconsistent"* ]]; then
        echo "ok    $name"
    else
        echo "FAIL  $name: exit $code, output '$out' (expected exit $want_exit, pending=$want_pending," \
            "inconsistent=$want_inconsistent)" >&2
        failures=$((failures + 1))
    fi
}

case_ "confirmed holds everything, rejected holds nothing" 0 0 0 "$A $B" \
    "$A:CONFIRMED $B:REJECTED" "$A:RESERVED $B:REFUNDED" "$A:RESERVED $B:RELEASED" "$A:SCHEDULED $B:CANCELLED"
case_ "received and closed hold everything too" 0 0 0 "$A $B" \
    "$A:RECEIVED $B:CLOSED" "$A:RESERVED $B:RESERVED" "$A:RESERVED $B:RESERVED" "$A:SCHEDULED $B:SCHEDULED"
case_ "declined at once: no rows in the participants" 0 0 0 "$A" "$A:REJECTED" "" "" ""
case_ "confirmed but the payment was refunded" 1 0 1 "$A" "$A:CONFIRMED" "$A:REFUNDED" "$A:RESERVED" "$A:SCHEDULED"
case_ "rejected but stock still reserved" 1 0 1 "$A" "$A:REJECTED" "$A:REFUNDED" "$A:RESERVED" ""
case_ "cancelled but delivery still scheduled" 1 0 1 "$A" "$A:CANCELLED" "$A:REFUNDED" "$A:RELEASED" "$A:SCHEDULED"
case_ "a saga still running" 1 1 0 "$A $C" "$A:CONFIRMED $C:PENDING" "$A:RESERVED $C:RESERVED" "$A:RESERVED" \
    "$A:SCHEDULED"
case_ "an id that never became an order is not counted" 0 0 0 "$A $C" "$A:REJECTED" "" "" ""
case_ "nothing placed" 0 0 0 "" "" "" "" ""

[[ $failures -eq 0 ]] && echo "reconcile fixture OK"
exit $failures
