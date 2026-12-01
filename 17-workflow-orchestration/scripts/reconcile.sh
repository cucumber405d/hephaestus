#!/usr/bin/env bash
# The saga's end state agrees across the four databases, for the orders a drill placed:
#   CONFIRMED | RECEIVED | CLOSED  =>  payment RESERVED, stock RESERVED, delivery SCHEDULED
#   REJECTED | CANCELLED           =>  no RESERVED payment, no RESERVED stock, no SCHEDULED delivery
#   PENDING                        =>  the saga still runs: waits up to RECONCILE_WAIT seconds (60) for it to end
# Usage: reconcile.sh <orders.txt>   (one order id per line)
# Prints "orders=<n> final=<n> pending=<n> inconsistent=<n>"; exit 0 only when pending=0 and inconsistent=0.
# RECONCILE_FAKE_DIR: read ordering.txt, payment.txt, inventory.txt, delivery.txt ("<order id> <status>" per line)
# from there instead of the databases, and do not wait (test/reconcile-fixture.sh).
set -euo pipefail

ORDERS="${1:?orders file}"
cd "$(dirname "$0")/.."   # 17-workflow-orchestration
compose() { MSYS_NO_PATHCONV=1 docker compose -f compose.yaml -p hephaestus-17 "$@"; }

ids=$(grep -E '^[0-9a-f-]{36}$' "$ORDERS" | sed "s/.*/'&'/" | paste -sd, - || true)
# rows <service> <query>: "<order id> <status>" lines
rows() {
    if [[ -n "${RECONCILE_FAKE_DIR:-}" ]]; then
        cat "$RECONCILE_FAKE_DIR/$1.txt"
    elif [[ -z "$ids" ]]; then
        true
    else
        compose exec -T postgres psql -U "$1" -d "$1" -AtF ' ' -c "$2" | tr -d '\r'
    fi
}
# relative to the subproject: Windows python cannot open MSYS paths like /tmp/... in every setup
mkdir -p target
TMP="$(mktemp -d target/reconcile.XXXXXX)"
trap 'rm -rf "$TMP"' EXIT
# The query results go through files: 300 orders are more than Windows allows on a command line
check() {
    rows ordering "select id, status from purchase_order where id in ($ids)" > "$TMP/ordering"
    rows payment "select order_id, status from payment_reservation where order_id in ($ids)" > "$TMP/payment"
    rows inventory "select order_id, status from stock_reservation where order_id in ($ids)" > "$TMP/inventory"
    rows delivery "select order_id, status from delivery where order_id in ($ids)" > "$TMP/delivery"
    python3 - "$TMP/ordering" "$TMP/payment" "$TMP/inventory" "$TMP/delivery" <<'PY' | tr -d '\r'
import sys

def table(path):
    with open(path) as rows:
        return dict(line.split()[:2] for line in rows if line.strip())

orders, payment, stock, delivery = (table(arg) for arg in sys.argv[1:5])
done = {"CONFIRMED", "RECEIVED", "CLOSED"}
undone = {"REJECTED", "CANCELLED"}
pending, inconsistent = [], []
for order, status in sorted(orders.items()):
    held = (payment.get(order) == "RESERVED", stock.get(order) == "RESERVED", delivery.get(order) == "SCHEDULED")
    if status in done and not all(held):
        inconsistent.append((order, status))
    elif status in undone and any(held):
        inconsistent.append((order, status))
    elif status not in done | undone:
        pending.append((order, status))
final = len(orders) - len(pending)
print(f"orders={len(orders)} final={final} pending={len(pending)} inconsistent={len(inconsistent)}")
for order, status in inconsistent:
    print(f"inconsistent {order} {status}: payment={payment.get(order, '-')} stock={stock.get(order, '-')} "
          f"delivery={delivery.get(order, '-')}")
for order, status in pending:
    print(f"pending      {order} {status}")
sys.exit(1 if pending or inconsistent else 0)
PY
}

waited=0
limit=$([[ -n "${RECONCILE_FAKE_DIR:-}" ]] && echo 0 || echo "${RECONCILE_WAIT:-60}")
until out=$(check); do
    # an inconsistency does not heal by waiting; only pending orders get time
    if ! grep -q ' inconsistent=0' <<< "$out" || [[ "$waited" -ge "$limit" ]]; then
        echo "$out"
        exit 1
    fi
    sleep 1
    waited=$((waited + 1))
done
echo "$out"
[[ "$waited" -eq 0 ]] || echo "reconciled after ${waited}s (sagas still running)"
