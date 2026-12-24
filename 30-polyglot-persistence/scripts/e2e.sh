#!/usr/bin/env bash
# 30 end to end in Docker Compose: the same cards in PostgreSQL and in MongoDB, a basket in Valkey, and the way of an
# item from the catalog's table through Debezium and Kafka into the search.
#   30-polyglot-persistence/scripts/e2e.sh      (SKIP_BUILD=true reuses images, KEEP_STACK=true keeps the stack up)
# Needs JDK 25, Docker, curl, python3.
set -euo pipefail
cd "$(dirname "$0")/.."   # 30-polyglot-persistence
# shellcheck source=lib.sh
. scripts/lib.sh
cleanup() { [ "${KEEP_STACK:-false}" = "true" ] || compose down -v > /dev/null 2>&1 || true; }
trap cleanup EXIT
# found <text>: how many items the search finds
found() { curl -sf "$SEARCH/api/search?q=$1" | json total; }
# wait_found <text> <count> <seconds>
wait_found() {
    local deadline=$((SECONDS + $3))
    until [ "$(found "$1")" = "$2" ]; do
        [ "$SECONDS" -lt "$deadline" ] || fail "search for $1 finds $(found "$1"), not $2, after $3 s"
        sleep 0.5
    done
}
PRICE='{"amount":"99.00","currency":"EUR"}'

scripts/stack-up.sh all

for side in "PostgreSQL $CATALOG" "MongoDB $CATALOG_MONGO"; do
    read -r store url <<< "$side"
    echo "==> cards in $store"
    sword=$(create "$url" '{"name":"Langschwert","category":"WEAPONS","price":{"amount":"120.50","currency":"EUR"},"attributes":{"bladeLengthCm":92.5,"steel":"C60"}}')
    [ -n "$sword" ] || fail "$store: no sword created"
    # ASCII only: Git Bash hands arguments to curl in the Windows code page
    create "$url" '{"name":"Plattenr\u00fcstung","category":"ARMOR","price":{"amount":"900","currency":"EUR"},"attributes":{"plates":12}}' > /dev/null
    [ "$(code -X POST "$url/api/items" -H 'Content-Type: application/json' -d '{"name":"Harnisch","category":"ARMOR","price":{"amount":"1","currency":"EUR"},"attributes":{"bladeLengthCm":9}}')" = 400 ] \
        || fail "$store: armor with a blade accepted"
    [ "$(curl -sf "$url/api/items?category=WEAPONS&attribute=bladeLengthCm&from=90&to=95" | json 0.id)" = "$sword" ] \
        || fail "$store: blade between 90 and 95 cm not found"
    ok "$store: attributes by category, found by range, a wrong one refused"
    [ "$(put "$url/api/items/$sword/price" 1 "$PRICE")" = 200 ] || fail "$store: price not changed"
    [ "$(put "$url/api/items/$sword/price" 1 "$PRICE")" = 412 ] || fail "$store: stale version accepted"
    [ "$(curl -sf "$url/api/items/$sword/prices" | json 1.amount)" = 99.00 ] || fail "$store: no price history"
    ok "$store: price changed with its history, the stale version answers 412"
done

echo "==> basket"
b="$BASKET/api/baskets/11111111-1111-4111-8111-111111111111"
curl -sf -X POST "$b/items" -H 'Content-Type: application/json' -d "{\"itemId\":\"$sword\",\"delta\":2}" > /dev/null
[ "$(curl -sf "$b" | json items.0.quantity)" = 2 ] || fail "basket does not hold 2 pieces"
ttl=$(compose exec -T valkey valkey-cli ttl basket:11111111-1111-4111-8111-111111111111 | tr -d '\r')
{ [ "$ttl" -gt 1700 ] && [ "$ttl" -le 1800 ]; } || fail "basket lives $ttl s, not 30 min"
[ "$(code -X DELETE "$b")" = 204 ] || fail "basket not deleted"
ok "basket: 2 pieces, lives $ttl s, deleted"

echo "==> from the catalog to the search"
hammer=$(create "$CATALOG" '{"name":"Schmiedehammer","category":"TOOLS","price":{"amount":"45","currency":"EUR"},"attributes":{"handleWood":"Esche"}}')
wait_found Schmiedehammer 1 10
ok "a new item is found within 10 s"
[ "$(put "$CATALOG/api/items/$hammer/price" 1 "$PRICE")" = 200 ] || fail "price of the hammer"
[ "$(put "$CATALOG/api/items/$hammer/attributes/steel" 2 '{"value":"C45"}')" = 200 ] || fail "attribute of the hammer"
sum=$(wait_equal 15) || fail "the index does not follow the changes"
ok "after two changes both sides have the checksum $sum"
[ "$(code -X DELETE "$CATALOG/api/items/$hammer")" = 204 ] || fail "hammer not deleted"
wait_found Schmiedehammer 0 10
sum=$(wait_equal 15) || fail "the index does not follow the deletion"
ok "the deleted item is gone, checksum $sum"

echo "==> what leaves the catalog"
compose exec -T kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 \
    --topic catalog.public.item --from-beginning --timeout-ms 10000 \
    --formatter-property print.key=true --formatter-property null.literal=NO-VALUE > target/topic.txt 2> target/topic.err || true
grep -q '"price_amount":"99.00"' target/topic.txt || fail "no item on the topic: $(head -c 300 target/topic.txt target/topic.err)"
! grep -q attributes target/topic.txt || fail "the attributes are on the topic"
# The text null looks the same on a console, but compaction removes an item only for a record without a value
tr -d '\r' < target/topic.txt | tr '\t' ' ' > target/topic-clean.txt
grep -qx "$hammer NO-VALUE" target/topic-clean.txt || fail "no real tombstone for the deleted item: $(grep "$hammer" target/topic-clean.txt | tail -1)"
policy=$(compose exec -T kafka /opt/kafka/bin/kafka-configs.sh --bootstrap-server localhost:9092 --describe --topic catalog.public.item)
grep -q 'cleanup.policy=compact' <<< "$policy" || fail "topic not compacted: $policy"
ok "the topic is compacted, carries only the columns of the contract, and the deletion is a real tombstone"
total=$(curl -sf "$SEARCH/api/search?q=Langschwert" | json total)
[ "$total" = 1 ] || fail "Langschwert found $total times: the one of MongoDB must not be in the index"
compose logs catalog-mongo > target/catalog-mongo.log 2>&1
grep -q 'the search index does not follow' target/catalog-mongo.log || fail "no warning in the log of catalog-mongo"
ok "cards in MongoDB do not reach the search, and its log says so"

docker stats --no-stream --format '{{.Name}} {{.MemUsage}}' | grep "$PROJECT" | tee target/memory.txt
echo "E2E OK"
