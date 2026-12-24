#!/usr/bin/env bash
# Failure drills: what happens to the shop when one of its stores fails, and how it comes back.
#   30-polyglot-persistence/scripts/drills.sh [1|2|3|4|all]       (default all; SKIP_BUILD=true reuses the images)
# 1 OpenSearch stopped while the catalog changes     2 the search index deleted, then rebuilt from the topic
# 3 the whole topic read a second time               4 Valkey killed (kill -9), without and with its append-only file
# Every drill first proves that the failure has happened. Rows: target/drills.txt. KEEP_STACK=true keeps the stack up.
set -euo pipefail
cd "$(dirname "$0")/.."   # 30-polyglot-persistence
# shellcheck source=lib.sh
. scripts/lib.sh
DRILL="${1:-all}"
case "$DRILL" in 1 | 2 | 3 | 4 | all) ;; *) echo "usage: $0 [1|2|3|4|all]" >&2; exit 2 ;; esac
ROWS=target/drills.txt
FAILED=0
cleanup() { [ "${KEEP_STACK:-false}" = "true" ] || compose down -v > /dev/null 2>&1 || true; }
trap cleanup EXIT

wanted() { [ "$DRILL" = all ] || [ "$DRILL" = "$1" ]; }
# row <n> <scenario> <catalog checksum> <index checksum> <what was measured> <ok|FAIL>
row() {
    printf 'row %s %-28s %-15s %-15s %-62s %s\n' "$@" | tee -a "$ROWS"
    [ "$6" = ok ] || FAILED=1
}
# verdict <catalog checksum> <index checksum>: ok only for two equal checksums that exist
verdict() { if [ -n "$1" ] && [ "$1" = "$2" ]; then echo ok; else echo FAIL; fi; }
status() { curl -sf "$SEARCH/api/search/rebuild" | json "$1"; }
# add_items <count>: creates them, prints one id per line
add_items() {
    for _ in $(seq 1 "$1"); do
        create "$CATALOG" '{"name":"Hufnagel","category":"TOOLS","price":{"amount":"1.20","currency":"EUR"},"attributes":{"handleWood":"Esche"}}'
    done
}
NEW_PRICE='{"amount":"1.50","currency":"EUR"}'
# caught_up <seconds>: until both checksums are equal; prints the seconds it took
caught_up() {
    local start=$SECONDS
    wait_equal "$1" > /dev/null || true
    echo $((SECONDS - start))
}

drill_1() {
    local ids id accepted=0 seconds
    ids=$(add_items 100)
    wait_equal 30 > /dev/null || fail "drill 1: the index does not follow before the failure"
    compose stop opensearch > /dev/null 2>&1
    [ "$(code "$SEARCH/api/search?q=Hufnagel")" = 503 ] || fail "drill 1 NOT STAGED: the search still answers"
    for id in $ids; do
        [ "$(put "$CATALOG/api/items/$id/price" 1 "$NEW_PRICE")" = 200 ] && accepted=$((accepted + 1))
    done
    accepted=$((accepted + $(add_items 100 | grep -c .)))
    compose start opensearch > /dev/null 2>&1
    seconds=$(caught_up 180)
    local here there result
    here=$(checksum_catalog); there=$(checksum_search); result=$(verdict "$here" "$there")
    [ "$accepted" = 200 ] || result=FAIL
    row 1 opensearch-stopped "$here" "$there" "$accepted of 200 changes accepted, equal ${seconds}s after the start" "$result"
}

drill_2() {
    local lost before here there seconds start result
    [ "$(checksum_catalog | cut -d: -f1)" -ge 100 ] || add_items 100 > /dev/null
    before=$(wait_equal 30) || fail "drill 2: the index does not follow before the failure"
    lost=$(status index)
    curl -sf -X DELETE "$OPENSEARCH/$lost" > /dev/null || fail "drill 2 NOT STAGED: index $lost not deleted"
    [ "$(code "$SEARCH/api/search?q=Hufnagel")" = 503 ] || fail "drill 2 NOT STAGED: the search still answers"
    start=$SECONDS
    curl -sf -X POST "$SEARCH/api/search/rebuild" > /dev/null || fail "drill 2: no rebuild"
    until [ "$(status state)" = LIVE ] && [ "$(status index)" != "$lost" ]; do
        [ $((SECONDS - start)) -lt 120 ] || break
        sleep 0.5
    done
    seconds=$((SECONDS - start))
    here=$(checksum_catalog); there=$(checksum_search); result=$(verdict "$here" "$there")
    [ "$there" = "$before" ] || result=FAIL
    row 2 index-deleted "$here" "$there" "503 without the index, rebuilt from the topic in ${seconds}s" "$result"
}

# versions: the sum of all item versions in the live index; it can only fall if an item falls back to an old state
versions() {
    curl -sf -X POST "$OPENSEARCH/items/_search" -H 'Content-Type: application/json' \
        -d '{"size":0,"aggs":{"versions":{"sum":{"field":"version"}}}}' | json aggregations.versions.value
}
# committed <group>: the offset the group will go on from
committed() {
    compose exec -T kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server localhost:9092 --describe \
        --offsets --group "$1" 2> /dev/null | tr -d '\r' | awk '$2 == "catalog.public.item" {print $4}'
}
drill_3() {
    local before sum group last seen fallen=0 looks=0 here there result start
    [ "$(checksum_catalog | cut -d: -f1)" -ge 100 ] || add_items 100 > /dev/null
    before=$(wait_equal 30) || fail "drill 3: the index does not follow before the failure"
    sum=$(versions)
    group=$(status index)
    last=$(committed "$group")
    compose stop search > /dev/null 2>&1
    compose exec -T kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server localhost:9092 --group "$group" \
        --topic catalog.public.item --reset-offsets --to-earliest --execute > target/drill-3.log 2>&1 \
        || fail "drill 3 NOT STAGED: $(tail -3 target/drill-3.log)"
    [ "$(committed "$group")" = 0 ] && [ "$last" -gt 100 ] || fail "drill 3 NOT STAGED: the group does not begin at 0"
    compose start search > /dev/null 2>&1
    # The old changes come by again, one after the other: look at the index itself until the service has read them all
    start=$SECONDS
    until [ "$(status lag)" = 0 ]; do
        seen=$(versions)
        looks=$((looks + 1))
        [ "$seen" = "$sum" ] || fallen=$((fallen + 1))
        [ $((SECONDS - start)) -lt 90 ] || break
    done
    here=$(checksum_catalog); there=$(checksum_search); result=$(verdict "$here" "$there")
    { [ "$there" = "$before" ] && [ "$fallen" = 0 ] && [ "$(committed "$group")" = "$last" ]; } || result=FAIL
    row 3 topic-read-twice "$here" "$there" "$last records read again, $fallen of $looks looks saw older versions" "$result"
}

# baskets <expected quantity>: how many of the 20 baskets still hold it
basket_url() { printf '%s/api/baskets/22222222-2222-4222-8222-%012d' "$BASKET" "$1"; }
baskets_kept() {
    local kept=0 n
    for n in $(seq 1 20); do
        [ "$(curl -sf "$(basket_url "$n")" | json items.0.quantity)" = 3 ] && kept=$((kept + 1))
    done
    echo "$kept"
}
drill_4() {
    local mode expected n kept result
    for mode in no yes; do
        compose rm -sfv valkey > /dev/null 2>&1
        VALKEY_APPENDONLY=$mode compose up -d --wait valkey > target/drill-4.log 2>&1 || { cat target/drill-4.log; fail "drill 4: valkey"; }
        for _ in $(seq 1 30); do [ "$(code "$(basket_url 1)")" = 200 ] && break; sleep 1; done
        for n in $(seq 1 20); do
            curl -sf -X POST "$(basket_url "$n")/items" -H 'Content-Type: application/json' \
                -d '{"itemId":"33333333-3333-4333-8333-333333333333","delta":3}' > /dev/null || fail "drill 4: basket $n"
        done
        [ "$(baskets_kept)" = 20 ] || fail "drill 4: not all baskets are filled"
        sleep 2   # appendfsync everysec: what is older than a second is on the disk
        compose kill -s KILL valkey > /dev/null 2>&1
        [ "$(code "$(basket_url 1)")" = 503 ] || fail "drill 4 NOT STAGED: the basket still answers"
        VALKEY_APPENDONLY=$mode compose up -d --wait valkey > target/drill-4.log 2>&1 || { cat target/drill-4.log; fail "drill 4: valkey"; }
        for _ in $(seq 1 30); do [ "$(code "$(basket_url 1)")" = 200 ] && break; sleep 1; done
        kept=$(baskets_kept)
        [ "$mode" = yes ] && expected=20 || expected=0
        [ "$kept" = "$expected" ] && result=ok || result=FAIL
        row 4 "valkey-killed-aof-$mode" - - "$kept of 20 baskets survived kill -9" "$result"
    done
}

scripts/stack-up.sh all
: > "$ROWS"
echo "==> drills"
for n in 1 2 3 4; do
    if wanted "$n"; then "drill_$n"; fi
done
[ "$FAILED" = 0 ] || { echo "DRILLS FAILED" >&2; exit 1; }
echo "DRILLS OK"
