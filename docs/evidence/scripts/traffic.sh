#!/usr/bin/env bash
# A shop with customers for the pictures: about two orders a second in both saga styles, most of them good, some over the
# credit limit or out of stock. In the middle third Delivery refuses one customer, so sagas roll back.
#   docs/evidence/scripts/traffic.sh [seconds]     (default 180; needs the stack of 11: scripts/stack-up.sh)
set -euo pipefail
seconds=${1:-180}
ordering=http://localhost:8080
delivery=http://localhost:8083
heal() { curl -fs -o /dev/null -X DELETE "$delivery/admin/faults" || true; }
trap heal EXIT
order() {   # order <customer> <style> <sku>
    curl -fs -o /dev/null -H 'Content-Type: application/json' \
        -d "{\"customerId\":\"$1\",\"saga\":\"$2\",\"lines\":[{\"sku\":\"$3\",\"quantity\":1}]}" "$ordering/api/orders"
}
# The seed data are 25 hammers and a credit of 1000 EUR: enough for the tests, not for a crowd
sql() { docker exec "$(docker compose -p hephaestus-11 ps -q postgres)" psql -q -U postgres -d "$1" -c "$2"; }
sql inventory "update stock_item set on_hand = 100000 where sku = 'HAMMER-01'"
sql payment "update account set credit_limit = 1000000 where customer_id <> 'bob'"
sql payment "insert into account (customer_id, credit_limit) values ('carol', 1000000) on conflict do nothing"

start=$SECONDS; n=0; broken=false
while [ $((SECONDS - start)) -lt "$seconds" ]; do
    passed=$((SECONDS - start))
    if [ "$broken" = false ] && [ "$passed" -ge $((seconds / 3)) ] && [ "$passed" -lt $((seconds * 2 / 3)) ]; then
        curl -fs -o /dev/null -X PUT -H 'Content-Type: application/json' \
            -d '{"failCustomers":["carol"],"delayMs":0}' "$delivery/admin/faults"
        broken=true; echo "$(date +%T) Delivery refuses carol"
    elif [ "$broken" = true ] && [ "$passed" -ge $((seconds * 2 / 3)) ]; then
        heal; broken=healed; echo "$(date +%T) Delivery works again"
    fi
    style=choreography; [ $((n % 2)) -eq 0 ] || style=orchestration
    case $((n % 10)) in
        3) order bob "$style" ANVIL-01 ;;        # over the credit limit
        7) order alice "$style" TONGS-01 ;;      # out of stock: the payment is refunded
        1 | 4 | 8) order carol "$style" HAMMER-01 ;;
        *) order alice "$style" HAMMER-01 ;;
    esac
    n=$((n + 1)); sleep 0.45
done
echo "ok    $n orders in $seconds s"
