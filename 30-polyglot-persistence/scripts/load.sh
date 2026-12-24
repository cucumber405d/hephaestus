#!/usr/bin/env bash
# Puts the same generated items into the databases themselves (100 000 POSTs would measure HTTP): PostgreSQL by COPY,
# MongoDB by mongoimport, both with the price history the services write. What was there before is gone. When the search
# runs, waits until Debezium and Kafka have carried everything into the index.
#   30-polyglot-persistence/scripts/load.sh <count> [cards|search]     (default: every store that runs)
set -euo pipefail
cd "$(dirname "$0")/.."   # 30-polyglot-persistence
# shellcheck source=lib.sh
. scripts/lib.sh
COUNT="${1:?count}"
[[ "$COUNT" =~ ^[0-9]+$ ]] || { echo "count must be a number: $COUNT" >&2; exit 2; }
runs() { [ -n "$(compose ps -q --status running "$1" 2> /dev/null)" ]; }
mkdir -p target
ITEMS="target/items-$COUNT.ndjson"
python3 scripts/generate.py "$COUNT" > "$ITEMS"

if runs postgres; then
    # E'\x01' never occurs in the data: COPY takes every line as one JSON value, quotes and backslashes included
    compose exec -T postgres sh -c 'cat > /tmp/items.ndjson' < "$ITEMS"
    compose exec -T postgres psql -q -v ON_ERROR_STOP=1 -U catalog -d catalog << 'SQL'
create temp table loaded (item jsonb);
\copy loaded from '/tmp/items.ndjson' with (format csv, quote E'\x01', delimiter E'\x02')
begin;
delete from item;
insert into item (id, name, description, category, price_amount, price_currency, attributes, version)
select (item ->> 'id')::uuid, item ->> 'name', item ->> 'description', item ->> 'category',
       (item ->> 'price')::numeric, 'EUR', item -> 'attributes', 1
from loaded;
insert into price_history (item_id, version, amount, currency, at)
select id, 1, price_amount, price_currency, now() from item;
commit;
vacuum analyze item, price_history;
SQL
    ok "PostgreSQL: $COUNT items"
fi

if runs mongo; then
    python3 - "$ITEMS" target/mongo-item.ndjson target/mongo-history.ndjson << 'PY'
import json, sys
number = lambda v: {"$numberDecimal": str(v)}
with open(sys.argv[1], encoding="utf-8") as items, \
        open(sys.argv[2], "w", encoding="utf-8", newline="\n") as cards, \
        open(sys.argv[3], "w", encoding="utf-8", newline="\n") as history:
    for line in items:
        i = json.loads(line)
        price = {"amount": number(i["price"]), "currency": "EUR"}
        attributes = {k: v if isinstance(v, str) else number(v) for k, v in i["attributes"].items()}
        cards.write(json.dumps({"_id": {"$uuid": i["id"]}, "name": i["name"], "description": i["description"],
                                "category": i["category"], "price": price, "attributes": attributes,
                                "version": {"$numberLong": "1"}}, ensure_ascii=False) + "\n")
        history.write(json.dumps({"item": {"$uuid": i["id"]}, "version": {"$numberLong": "1"}, "price": price,
                                  "at": {"$date": "2026-12-24T00:00:00Z"}}) + "\n")
PY
    compose exec -T mongo mongosh --quiet catalog --eval 'db.item.deleteMany({}); db.price_history.deleteMany({})' > /dev/null
    for pair in mongo-item:item mongo-history:price_history; do
        compose exec -T mongo mongoimport --quiet --db catalog --collection "${pair#*:}" --numInsertionWorkers 4 \
            < "target/${pair%:*}.ndjson"
    done
    n=$(compose exec -T mongo mongosh --quiet catalog --eval 'print(db.item.countDocuments({}) + " " + db.price_history.countDocuments({}))' | tr -d '\r')
    [ "$n" = "$COUNT $COUNT" ] || fail "MongoDB holds $n items and price entries, not $COUNT each"
    ok "MongoDB: $COUNT items"
fi

if runs postgres && runs mongo; then
    a=$(checksum_catalog); b=$(curl -sf "$CATALOG_MONGO/api/items/checksum" | json checksum)
    [ "$a" = "$b" ] || fail "different data: PostgreSQL $a, MongoDB $b"
    ok "both catalogs hold the same items: $a"
fi
if runs search; then
    start=$SECONDS
    # First the lag, which costs nothing; a checksum reads all items on both sides. Debezium needs a moment to begin.
    sleep 5
    until [ "$(status lag)" = 0 ]; do
        [ $((SECONDS - start)) -lt 1200 ] || fail "the index still lags by $(status lag) changes"
        sleep 1
    done
    sum=$(wait_equal 300) || fail "the index has not followed"
    ok "the index followed $((SECONDS - start)) s after the load: $sum"
fi
