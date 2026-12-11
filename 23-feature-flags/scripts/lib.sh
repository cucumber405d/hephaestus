# Shared helpers of the 23 cluster scripts (sourced).
NS=hephaestus-23
LOAD_IMAGE="${LOAD_IMAGE:-grafana/k6:${K6_VERSION:-2.4.0}}"
INGRESS="${INGRESS:-http://127.0.0.1}"
HOST=flags.localtest.me
# TONGS-01 has no stock: every order is a 409, so load never drains Inventory and every answer carries the header
SHORT_ORDER='{"lines":[{"sku":"TONGS-01","quantity":1}]}'

k() { MSYS_NO_PATHCONV=1 kubectl -n "$NS" "$@"; }
ok() { echo "ok    $*"; }
fail() { echo "FAIL  $*" >&2; exit 1; }
now() { date +%s; }
# status code through the ingress; 000 when curl itself failed (never an exit under set -e)
code() { curl -s -o /dev/null -w '%{http_code}' -H "Host: $HOST" "$@" || true; }

# order_as <customer>: POSTs the short order as that customer; prints "<status> <X-Stock-Precheck>"
order_as() {
    curl -s -o /dev/null -D - -H "Host: $HOST" -H 'Content-Type: application/json' -H "X-Customer-Id: $1" \
        -d "$SHORT_ORDER" "$INGRESS/api/orders" 2>/dev/null | tr -d '\r' \
        | awk 'NR == 1 { s = $2 } tolower($1) == "x-stock-precheck:" { h = $2 } END { print s, h }' || true
}

# sweep: how many of the customers c-0..c-99 Ordering puts into the stock precheck right now
sweep() {
    local i on=0
    for i in $(seq 0 99); do
        case "$(order_as "c-$i")" in *" on") on=$((on + 1)) ;; esac
    done
    echo "$on"
}
