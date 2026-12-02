#!/usr/bin/env bash
# The same API smoke against every start variant of the catalog: a native image that built but breaks on a
# reflective path, or a variant that does not start, fails here — not later in a benchmark table.
#   scripts/e2e.sh                 (VARIANTS="jvm native" to choose; images from scripts/build-images.sh)
# Per variant: category and item created, Idempotency-Key replay returns the same item, ETag -> 304, JSON Merge
# Patch with If-Match, search, problem+json on 404, the contract served. Needs Docker, curl, python3.
set -Eeuo pipefail

cd "$(dirname "$0")/.."   # 18-fast-startup
source scripts/lib.sh
VARIANTS="${VARIANTS:-$VARIANTS_ALL}"
BASE=http://localhost:18080
RUN="target/e2e-$(date +%Y%m%d-%H%M%S)"
mkdir -p "$RUN"
NAME=fs-e2e

ok() { echo "ok    $*"; }
fail() {
    echo "FAIL  $*" >&2
    dock logs "$NAME" 2>&1 | tail -40 >&2 || true
    exit 1
}
cleanup() {
    dock rm -f "$NAME" > /dev/null 2>&1 || true
    compose down -v > /dev/null 2>&1 || true
}
trap cleanup EXIT
trap 'echo "FAIL  line $LINENO: $BASH_COMMAND" >&2' ERR
# json <path> reads a value from stdin, e.g. json id, json content.0.id
json() { python3 -c 'import json,sys
v=json.load(sys.stdin)
for k in sys.argv[1].split("."):
    v=v[int(k)] if isinstance(v,list) else v.get(k)
print("" if v is None else v)' "$1" | tr -d '\r'; }
# req <method> <path> [curl args...]: body to $RUN/body, headers to $RUN/headers, prints the status
req() {
    local method="$1" path="$2"
    shift 2
    curl -s -o "$RUN/body" -D "$RUN/headers" -w '%{http_code}' -X "$method" "$BASE$path" "$@" || true
}
header() { sed -n "s/^$1: *//Ip" "$RUN/headers" | tr -d '\r' | head -1; }
expect() { [ "$1" = "$2" ] || fail "$3: status $1, expected $2: $(head -c 300 "$RUN/body")"; }

smoke() {
    local variant="$1" status category item etag key
    status=$(req POST /api/categories -H 'Content-Type: application/json' -d "{\"name\":\"tools-$variant\"}")
    expect "$status" 201 "create category"
    category=$(json id < "$RUN/body")

    key="e2e-$variant-$(date +%s)"
    local item_body="{\"name\":\"anvil\",\"price\":{\"amount\":\"120.00\",\"currency\":\"EUR\"},\"categoryId\":\"$category\"}"
    status=$(req POST /api/items -H 'Content-Type: application/json' -H "Idempotency-Key: $key" -d "$item_body")
    expect "$status" 201 "create item"
    item=$(json id < "$RUN/body")
    status=$(req POST /api/items -H 'Content-Type: application/json' -H "Idempotency-Key: $key" -d "$item_body")
    [ "$status" = 200 ] || [ "$status" = 201 ] || fail "idempotent replay: status $status"
    [ "$(json id < "$RUN/body")" = "$item" ] || fail "idempotent replay: another item"

    status=$(req GET "/api/items/$item")
    expect "$status" 200 "get item"
    etag=$(header ETag)
    [ -n "$etag" ] || fail "no ETag"
    expect "$(req GET "/api/items/$item" -H "If-None-Match: $etag")" 304 "conditional get"

    status=$(req PATCH "/api/items/$item" -H 'Content-Type: application/merge-patch+json' -H "If-Match: $etag" \
        -d '{"name":"anvil xl","description":"heavy"}')
    expect "$status" 200 "merge patch"
    [ "$(json name < "$RUN/body")" = "anvil xl" ] || fail "merge patch: name not changed"

    # minPrice too: the load uses it (a native reflection gap there would only show as errors under load)
    expect "$(req GET "/api/items?category=$category&q=xl&minPrice=100")" 200 "search"
    [ "$(json content.0.id < "$RUN/body")" = "$item" ] || fail "search: item not found"

    expect "$(req GET "/api/items/00000000-0000-4000-8000-000000000000")" 404 "unknown item"
    header Content-Type | grep -q 'application/problem+json' || fail "404 is not problem+json"

    # the contract as a static resource (a native image only has resources it was told about: NativeHints);
    # Swagger UI is not checked: with springdoc.api-docs.enabled=false springdoc is off as a whole (also in 02)
    expect "$(req GET /catalog-api.yaml)" 200 "contract"
}

for variant in $VARIANTS; do
    echo "==> $variant"
    fresh_db
    dock rm -f "$NAME" > /dev/null 2>&1 || true
    # shellcheck disable=SC2046
    dock run -d --name "$NAME" $(run_opts) -p 127.0.0.1:18080:8080 "hephaestus/fs-catalog:$variant" > /dev/null
    for _ in $(seq 1 120); do
        [ "$(code "$BASE/actuator/health/readiness")" = 200 ] && break
        dock inspect -f '{{.State.Running}}' "$NAME" | grep -q true || fail "$variant exited"
        sleep 0.5
    done
    [ "$(code "$BASE/actuator/health/readiness")" = 200 ] || fail "$variant not ready"
    smoke "$variant"
    dock logs "$NAME" > "$RUN/$variant.log" 2>&1
    ok "E2E OK $variant"
    dock rm -f "$NAME" > /dev/null
done
echo "E2E OK"
