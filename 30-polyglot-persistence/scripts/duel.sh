#!/usr/bin/env bash
# One of the two duels, with a stack of its own: the same data on both sides, warm-up, three runs with the sides
# alternating, the times from the stores themselves (X-Store-Time-Us), space, abilities, and the verdict by the rule.
#   30-polyglot-persistence/scripts/duel.sh cards|search [count]       (default 100000 items; SKIP_BUILD=true)
# cards: PostgreSQL (jsonb) against MongoDB; search: PostgreSQL (tsvector, pg_trgm) against OpenSearch.
# RUNS=3 VUS=4 WARMUP=15 MEASURE=30 (seconds); KEEP_STACK=true keeps the stack. Result: target/duel-<name>/report.md.
# For numbers to be written down: nothing else on the machine, the kind cluster stopped. Exit 0 whoever wins.
set -euo pipefail
cd "$(dirname "$0")/.."   # 30-polyglot-persistence
# shellcheck source=lib.sh
. scripts/lib.sh
DUEL="${1:-}"
COUNT="${2:-100000}"
case "$DUEL" in cards | search) ;; *) echo "usage: $0 cards|search [count]" >&2; exit 2 ;; esac
[[ "$COUNT" =~ ^[0-9]+$ ]] && [ "$COUNT" -ge 1000 ] || { echo "count must be a number from 1000: $COUNT" >&2; exit 2; }
RUNS="${RUNS:-3}" VUS="${VUS:-4}" WARMUP="${WARMUP:-15}" MEASURE="${MEASURE:-30}"
LOAD_IMAGE="${LOAD_IMAGE:-grafana/k6:${K6_VERSION:-2.4.0}}"
OUT="target/duel-$DUEL"
cleanup() { [ "${KEEP_STACK:-false}" = "true" ] || compose down -v > /dev/null 2>&1 || true; }
trap cleanup EXIT
mkdir -p "$OUT"
: > "$OUT/runs.ndjson"
: > "$OUT/abilities.ndjson"
: > "$OUT/sizes.ndjson"

sql() { compose exec -T postgres psql -qAt -v ON_ERROR_STOP=1 -U catalog -d catalog -c "$1" | tr -d '\r'; }
mongo() { compose exec -T mongo mongosh --quiet catalog --eval "$1" | tr -d '\r'; }
# size <side> <what> <bytes>
size() {
    [[ "$3" =~ ^[0-9]+$ ]] || fail "no size of $2 on $1: $3"
    printf '{"side":"%s","what":"%s","bytes":%s}\n' "$@" >> "$OUT/sizes.ndjson"
}
# able <side> <ability> <command...>: whether the command succeeds
able() {
    local side=$1 ability=$2 result=true
    shift 2
    "$@" > /dev/null 2>&1 || result=false
    printf '{"side":"%s","ability":"%s","ok":%s}\n' "$side" "$ability" "$result" >> "$OUT/abilities.ndjson"
}
# run <side> <number> <service> [path of the search]
run() {
    local result
    result=$(MSYS_NO_PATHCONV=1 docker run --rm --network "${PROJECT}_default" -v "$(host_path duel):/duel:ro" \
        -v "$(host_path "$OUT"):/data:ro" -e BASE="http://$3:8080" -e SEARCH_PATH="${4:-}" -e VUS="$VUS" \
        -e WARMUP="$WARMUP" -e MEASURE="$MEASURE" "$LOAD_IMAGE" run --quiet "/duel/$DUEL.js" 2> "$OUT/$1-$2.log" \
        | grep '^{') || { tail -5 "$OUT/$1-$2.log" >&2; fail "run $2 of $1"; }
    printf '{"side":"%s","run":%s,%s\n' "$1" "$2" "${result#\{}" >> "$OUT/runs.ndjson"
    echo "      run $2 $1: p95 $(json ops.all.p95 <<< "$result") us, $(json ops.all.count <<< "$result") requests"
}

scripts/stack-up.sh "$DUEL"
scripts/load.sh "$COUNT"
echo "==> duel $DUEL"
if [ "$DUEL" = cards ]; then
    # The text search belongs to the other duel: here it would only make PostgreSQL's rows and writes bigger
    sql 'drop index item_name_trigrams'
    sql 'alter table item drop column search'
    sql 'vacuum full analyze item'
    python3 -c 'import json,sys
ids=[json.loads(l)["id"] for l in open(sys.argv[1],encoding="utf-8")]
json.dump(ids[::max(1,len(ids)//10000)],open(sys.argv[2],"w"))' "target/items-$COUNT.ndjson" "$OUT/ids.json"

    # The databases themselves are asked, past the service: a second writer would not have its checks
    not() { ! "$@"; }
    card_sql() { sql "insert into item (id, name, category, price_amount, price_currency, attributes, version) values (gen_random_uuid(), 'x', 'WEAPONS', $1, 'EUR', '$2', 1)"; }
    card_mongo() { mongo "db.item.insertOne({_id: UUID(), name: 'x', category: 'WEAPONS', price: {amount: NumberDecimal('$1'), currency: 'EUR'}, attributes: $2, version: NumberLong(1)})"; }
    before="$(sql 'select count(*) from item') $(mongo 'print(db.item.countDocuments({}))')"
    able PostgreSQL "database rejects a weapon without a blade length" not card_sql 1 '{}'
    able MongoDB "database rejects a weapon without a blade length" not card_mongo 1 '{}'
    able PostgreSQL "database rejects a blade length that is text" not card_sql 1 '{"bladeLengthCm": "long"}'
    able MongoDB "database rejects a blade length that is text" not card_mongo 1 '{"bladeLengthCm": "long"}'
    able PostgreSQL "database rejects a negative price" not card_sql -1 '{"bladeLengthCm": 1}'
    able MongoDB "database rejects a negative price" not card_mongo -1 '{bladeLengthCm: NumberDecimal("1")}'
    # A right card gets in on both sides, otherwise the three refusals prove nothing
    card_sql 1 '{"bladeLengthCm": 1}' || fail "PostgreSQL rejects a right card too"
    card_mongo 1 '{bladeLengthCm: NumberDecimal("1")}' > /dev/null || fail "MongoDB rejects a right card too"
    sql "delete from item where name = 'x'"; mongo "db.item.deleteMany({name: 'x'})" > /dev/null
    after="$(sql 'select count(*) from item') $(mongo 'print(db.item.countDocuments({}))')"
    [ "$before" = "$after" ] || echo "note  a wrong card got in: $before, now $after"

    size PostgreSQL "cards and price history" "$(sql "select pg_table_size('item') + pg_table_size('price_history')")"
    size PostgreSQL "their indexes" "$(sql "select pg_indexes_size('item') + pg_indexes_size('price_history')")"
    mongo 'db.adminCommand({fsync: 1})' > /dev/null
    size MongoDB "cards and price history" "$(mongo 'print(db.item.stats().storageSize + db.price_history.stats().storageSize)')"
    size MongoDB "their indexes" "$(mongo 'print(db.item.stats().totalIndexSize + db.price_history.stats().totalIndexSize)')"
    A=(PostgreSQL catalog) B=(MongoDB catalog-mongo)
else
    python3 scripts/duel_report.py quality PostgreSQL "$CATALOG/api/items/search" duel/queries.json "target/items-$COUNT.ndjson" >> "$OUT/abilities.ndjson"
    python3 scripts/duel_report.py quality OpenSearch "$SEARCH/api/search" duel/queries.json "target/items-$COUNT.ndjson" >> "$OUT/abilities.ndjson"
    size PostgreSQL "what the search adds" "$(sql "select pg_relation_size('item_search') + pg_relation_size('item_name_trigrams') + (select sum(pg_column_size(search)) from item)")"
    size OpenSearch "what the search adds" "$(curl -sf "$OPENSEARCH/items/_stats/store" | json _all.primaries.store.size_in_bytes)"
    A=(PostgreSQL catalog /api/items/search) B=(OpenSearch search /api/search)
fi

# Run 0 is not counted: the first requests of a new JVM measure its compiler
run "${A[@]:0:1}" 0 "${A[@]:1}"
run "${B[@]:0:1}" 0 "${B[@]:1}"
: > "$OUT/runs.ndjson"
for n in $(seq 1 "$RUNS"); do
    first=("${A[@]}") second=("${B[@]}")
    [ $((n % 2)) = 1 ] || { first=("${B[@]}"); second=("${A[@]}"); }
    run "${first[0]}" "$n" "${first[@]:1}"
    run "${second[0]}" "$n" "${second[@]:1}"
done
{
    echo "Duel $DUEL, $COUNT items, $RUNS runs of ${MEASURE} s after ${WARMUP} s warm-up and one run not counted, $VUS virtual users, sides alternating."
    echo "Docker: $(docker info --format '{{.NCPU}} CPUs, {{.OperatingSystem}}' | tr -d '\r'), $(date +%F)."
    echo
    python3 scripts/duel_report.py report "$OUT"
} > "$OUT/report.md" || { cat "$OUT/report.md"; fail "no verdict"; }
cat "$OUT/report.md"
