#!/usr/bin/env bash
# End-to-end test of the 23 stack in Docker Compose, through the Gateway only (what a client would see):
# API versions, ordering, business errors, the hidden internal API, the feature flags switched on the fly through
# scripts/flags.sh (stock precheck rollout, wholesale lines limit, the intake kill switch, Ordering without flagd),
# and an Inventory outage (503 + Retry-After).
#   23-feature-flags/scripts/e2e.sh          (SKIP_BUILD=true to reuse images, KEEP_STACK=true to keep it up)
# Needs JDK 25 and Docker.
set -euo pipefail

cd "$(dirname "$0")/.."   # 23-feature-flags
PROJECT=hephaestus-23
BASE="http://localhost:${GATEWAY_PORT:-23080}"

ok() { echo "ok    $*"; }
fail() {
    echo "FAIL  $*" >&2
    docker compose -p "$PROJECT" logs --tail=60 >&2 || true
    exit 1
}
compose() { docker compose -p "$PROJECT" "$@"; }
cleanup() {
    if [ "${KEEP_STACK:-false}" != "true" ]; then
        compose down -v >/dev/null 2>&1 || true
    fi
}
# status code of a request; extra curl arguments pass through
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
# POST an order; extra curl arguments (headers) pass through
order() {
    local body=$1
    shift
    curl -s -D - -o /tmp/23-e2e-body.json -H 'Content-Type: application/json' "$@" -d "$body" "$BASE/api/orders"
}
status() { echo "$1" | head -1 | cut -d' ' -f2; }
header() { echo "$1" | tr -d '\r' | sed -n "s/^$2: *//Ip"; }
# an order of N lines of one SKU, quantity 1 each
lines() {
    local i body='{"lines":['
    for i in $(seq 1 "$2"); do
        if [ "$i" -gt 1 ]; then body+=','; fi
        body+="{\"sku\":\"$1\",\"quantity\":1}"
    done
    echo "$body]}"
}
flags() { scripts/flags.sh "$@" >/dev/null; }
SHORT='{"lines":[{"sku":"SWORD-01","quantity":3},{"sku":"TONGS-01","quantity":1}]}'
# wait up to $1 seconds until the order $2 answers with status $3 and X-Stock-Precheck $4 (empty = any)
await_order() {
    local deadline=$(($(date +%s) + $1)) got
    while :; do
        got=$(order "$2")
        if [ "$(status "$got")" = "$3" ] && { [ -z "$4" ] || [ "$(header "$got" X-Stock-Precheck)" = "$4" ]; }; then
            return 0
        fi
        [ "$(date +%s)" -lt "$deadline" ] || return 1
        sleep 1
    done
}

if [ "${SKIP_BUILD:-false}" != "true" ]; then
    echo "==> images"
    ../mvnw -B -ntp -f pom.xml package jib:dockerBuild -DskipTests -Dspotless.check.skip=true
fi

echo "==> stack"
compose down -v >/dev/null 2>&1 || true
trap cleanup EXIT
compose up -d
for _ in $(seq 1 90); do
    if [ "$(code -H 'API-Version: 2' "$BASE/api/stock/ANVIL-01")" = "200" ] \
        && [ "$(code "$BASE/api/orders/availability/ANVIL-01")" = "200" ]; then
        break
    fi
    sleep 2
done
[ "$(code "$BASE/api/orders/availability/ANVIL-01")" = "200" ] || fail "stack did not become ready"
ok "stack ready behind the gateway"

echo "==> API versions (Inventory, through the gateway)"
headers=$(curl -s -D - -o /tmp/23-e2e-body.json -H 'API-Version: 1' "$BASE/api/stock/ANVIL-01")
grep -q '"available":10' /tmp/23-e2e-body.json || fail "v1 body: $(cat /tmp/23-e2e-body.json)"
grep -q 'onHand' /tmp/23-e2e-body.json && fail "v1 must not show onHand"
echo "$headers" | grep -qi '^Deprecation:' || fail "v1 must carry a Deprecation header"
echo "$headers" | grep -qi '^X-Gateway: hephaestus' || fail "missing X-Gateway header"
ok "v1: available only, Deprecation header"
curl -fs -H 'API-Version: 2' "$BASE/api/stock/ANVIL-01" | grep -q '"onHand":10' || fail "v2 body"
ok "v2: onHand/reserved/available"
[ "$(code -H 'API-Version: 3' "$BASE/api/stock/ANVIL-01")" = "400" ] || fail "unsupported version must be 400"
ok "v3: 400"

echo "==> orders"
headers=$(order '{"lines":[{"sku":"ANVIL-01","quantity":2}]}')
echo "$headers" | head -1 | grep -q ' 201' || fail "place order: $(echo "$headers" | head -1) $(cat /tmp/23-e2e-body.json)"
location=$(echo "$headers" | tr -d '\r' | sed -n 's/^[Ll]ocation: *//p')
path=$(echo "$location" | sed 's#^https\{0,1\}://[^/]*##')
curl -fs "$BASE$path" | grep -q '"status":"CONFIRMED"' || fail "GET $path"
ok "POST /api/orders 201, GET $path CONFIRMED (Location: $location)"
curl -fs "$BASE/api/orders/availability/ANVIL-01" | grep -q '"available":8' || fail "availability after order"
ok "availability 10 -> 8"

# Capture first: piping curl -D - straight into head would SIGPIPE curl and, with pipefail, fail a passing check
headers=$(order '{"lines":[{"sku":"TONGS-01","quantity":1}]}')
echo "$headers" | head -1 | grep -q ' 409' || fail "out of stock must be 409"
# "sku" from Inventory, or "skus" if the anonymous customer falls into the precheck rollout
grep -q 'TONGS-01' /tmp/23-e2e-body.json || fail "409 must name the SKU"
ok "out of stock: 409 insufficient-stock"
headers=$(order '{"lines":[{"sku":"NOPE-01","quantity":1}]}')
echo "$headers" | head -1 | grep -q ' 422' || fail "unknown SKU must be 422"
ok "unknown SKU: 422"
[ "$(code -H 'Content-Type: application/json' -d '{}' "$BASE/api/reservations")" = "404" ] \
    || fail "internal /api/reservations must not be reachable through the gateway"
ok "internal reservation API: 404 at the gateway"

echo "==> feature flags"
flags set order-stock-precheck 100
# The first switch also waits for Ordering's provider to be in sync: on a busy start its first connection to flagd can
# miss the 1 s init deadline, and the reconnect backs off up to ~12 s (Ordering serves the defaults meanwhile)
await_order 60 "$SHORT" 409 on || fail "precheck 100 %: header never became on"
grep -q '"skus":\["SWORD-01","TONGS-01"\]' /tmp/23-e2e-body.json || fail "precheck must name both SKUs: $(cat /tmp/23-e2e-body.json)"
ok "precheck 100 %: 409 with both short SKUs, X-Stock-Precheck: on"
flags set order-stock-precheck 0
await_order 30 "$SHORT" 409 off || fail "precheck 0 %: header never became off"
grep -q '"skus"' /tmp/23-e2e-body.json && fail "without precheck Inventory names one SKU: $(cat /tmp/23-e2e-body.json)"
ok "precheck 0 %: 409 from Inventory with one SKU, X-Stock-Precheck: off"

wholesale=(-H 'X-Customer-Id: c-wholesale' -H 'X-Customer-Segment: wholesale')
headers=$(order "$(lines HAMMER-01 21)" "${wholesale[@]}")
[ "$(status "$headers")" = "201" ] || fail "wholesale 21 lines: $(status "$headers") $(cat /tmp/23-e2e-body.json)"
headers=$(order "$(lines HAMMER-01 51)" "${wholesale[@]}")
[ "$(status "$headers")" = "400" ] || fail "wholesale 51 lines must be 400: $(status "$headers")"
headers=$(order "$(lines HAMMER-01 21)" -H 'X-Customer-Id: c-retail')
[ "$(status "$headers")" = "400" ] || fail "retail 21 lines must be 400: $(status "$headers")"
ok "lines limit: wholesale 21 -> 201, wholesale 51 -> 400, retail 21 -> 400"

flags set order-intake off
started=$(date +%s)
await_order 10 '{"lines":[{"sku":"ANVIL-01","quantity":1}]}' 503 "" || fail "intake off: no 503 within 10 s"
elapsed=$(($(date +%s) - started))
header "$(order '{"lines":[{"sku":"ANVIL-01","quantity":1}]}')" Retry-After | grep -q '^5$' || fail "503 must carry Retry-After: 5"
grep -q 'intake-paused' /tmp/23-e2e-body.json || fail "503 must be intake-paused: $(cat /tmp/23-e2e-body.json)"
[ "$(code "$BASE/api/orders/availability/ANVIL-01")" = "200" ] || fail "reads must stay up while intake is paused"
ok "intake off: 503 intake-paused in ${elapsed}s, reads 200"
flags set order-intake on
await_order 10 '{"lines":[{"sku":"ANVIL-01","quantity":1}]}' 201 "" || fail "intake on: no 201 within 10 s"
ok "intake on: 201"

echo "==> Ordering without flagd"
flags set order-stock-precheck 100
# Not a timed hypothesis (the kill switch is): room for an in-process sync stream that is reconnecting on a busy runner
await_order 30 "$SHORT" 409 on || fail "precheck back to 100 %"
compose stop flagd >/dev/null
compose restart ordering >/dev/null
for _ in $(seq 1 60); do
    [ "$(code "$BASE/api/orders/availability/ANVIL-01")" = "200" ] && break
    sleep 2
done
headers=$(order '{"lines":[{"sku":"ANVIL-01","quantity":1}]}')
[ "$(status "$headers")" = "201" ] || fail "without flagd Ordering must take orders: $(status "$headers")"
[ "$(header "$headers" X-Stock-Precheck)" = "off" ] || fail "without flagd the precheck default is off"
ok "flagd down, Ordering restarted: 201 with the defaults (precheck off)"
compose start flagd >/dev/null
started=$(date +%s)
await_order 60 "$SHORT" 409 on || fail "flagd back: the flags never came back"
ok "flagd back: flags back in $(($(date +%s) - started))s (precheck on)"

echo "==> Inventory outage"
compose stop inventory >/dev/null
started=$(date +%s)
headers=$(order '{"lines":[{"sku":"HAMMER-01","quantity":1}]}')
elapsed=$(($(date +%s) - started))
echo "$headers" | head -1 | grep -q ' 503' || fail "outage must be 503: $(echo "$headers" | head -1)"
echo "$headers" | grep -qi '^Retry-After: 5' || fail "503 must carry Retry-After"
[ "$elapsed" -le 5 ] || fail "outage answer took ${elapsed}s; timeouts must keep it short"
ok "503 inventory-unavailable with Retry-After in ${elapsed}s"
compose start inventory >/dev/null

echo "E2E OK"
