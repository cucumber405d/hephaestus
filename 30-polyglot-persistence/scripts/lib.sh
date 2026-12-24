# Shared helpers of the 30 scripts (sourced from 30-polyglot-persistence): the stack, its URLs, HTTP and JSON.
# shellcheck shell=bash
PROJECT=hephaestus-30
CATALOG=http://localhost:18300
BASKET=http://localhost:18301
SEARCH=http://localhost:18302
CONNECT=http://localhost:18303
CATALOG_MONGO=http://localhost:18304
OPENSEARCH=http://localhost:18305
export CATALOG BASKET SEARCH CONNECT CATALOG_MONGO OPENSEARCH

# Git Bash: MSYS_NO_PATHCONV keeps container paths (/opt/kafka/bin) from becoming C:/...
compose() { MSYS_NO_PATHCONV=1 docker compose -f compose.yaml -p "$PROJECT" --profile all "$@"; }
ok() { echo "ok    $*"; }
fail() {
    echo "FAIL  $*" >&2
    compose ps -a >&2 || true
    compose logs --tail=40 catalog catalog-mongo basket search connect >&2 || true
    exit 1
}
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
# json <path> reads a value from stdin: json id, json items.0.name; no JSON (the service said no) gives an empty line
json() { python3 -c 'import json,sys
try: v=json.load(sys.stdin)
except ValueError: v=None
for k in sys.argv[1].split("."):
    v=None if v is None else v[int(k)] if isinstance(v,list) else v.get(k)
print("" if v is None else v)' "$1" | tr -d '\r'; }
# wait_ready <service url> <seconds>
wait_ready() {
    local deadline=$((SECONDS + $2))
    until [ "$(code "$1/actuator/health/readiness")" = "200" ]; do
        [ "$SECONDS" -lt "$deadline" ] || return 1
        sleep 1
    done
}
# create <catalog url> <json>: the new item's id
create() { curl -sf -X POST "$1/api/items" -H 'Content-Type: application/json' -d "$2" | json id; }
# put <url> <version> <json>: the HTTP status
put() { code -X PUT "$1" -H "If-Match: \"$2\"" -H 'Content-Type: application/json' -d "$3"; }
# status index|state|lag: the generation of the search index that is built, otherwise the live one
status() { curl -sf "$SEARCH/api/search/rebuild" | json "$1"; }
checksum_catalog() { curl -sf "$CATALOG/api/items/checksum" | json checksum; }
checksum_search() { curl -sf "$SEARCH/api/search/checksum" | json checksum; }
# wait_equal <seconds>: the index has caught up with the catalog; prints the checksum
wait_equal() {
    local deadline=$((SECONDS + $1)) wanted got
    wanted=$(checksum_catalog)
    while :; do
        got=$(checksum_search || true)
        [ "$got" = "$wanted" ] && { echo "$wanted"; return 0; }
        [ "$SECONDS" -lt "$deadline" ] || { echo "catalog $wanted, index ${got:-no answer}" >&2; return 1; }
        sleep 1
    done
}
# host_path <directory>: absolute; Git Bash gives C:/..., which docker -v wants on Windows
host_path() { (cd "$1" && { pwd -W 2> /dev/null || pwd; }); }
