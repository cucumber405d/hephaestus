# Shared helpers of the 24 cluster scripts (sourced).
NS=hephaestus-24
INGRESS="${INGRESS:-http://127.0.0.1}"
HOST=chaos.localtest.me
CURL_IMAGE="${CURL_IMAGE:-curlimages/curl:8.17.0}"

k() { MSYS_NO_PATHCONV=1 kubectl -n "$NS" "$@"; }
ok() { echo "ok    $*"; }
fail() { echo "FAIL  $*" >&2; exit 1; }
now() { date +%s; }
# status code through the ingress; 000 when curl itself failed (never an exit under set -e)
code() { curl -s -o /dev/null -w '%{http_code}' -H "Host: $HOST" "$@" || true; }
