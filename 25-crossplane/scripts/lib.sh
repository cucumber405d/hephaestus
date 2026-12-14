# Shared helpers of the 25 cluster scripts (sourced).
NS=hephaestus-25
INGRESS="${INGRESS:-http://127.0.0.1}"
HOST=crossplane.localtest.me
# Full resource names: "app" is also the short name of the Argo CD Application, and a stale
# discovery cache right after the XRD install resolves it there.
APP=apps.platform.hephaestus.ibikus.de
DB=databases.platform.hephaestus.ibikus.de

k() { MSYS_NO_PATHCONV=1 kubectl -n "$NS" "$@"; }
ok() { echo "ok    $*"; }
fail() { echo "FAIL  $*" >&2; exit 1; }
now() { date +%s; }
# status code through the ingress for a host; 000 when curl itself failed
code() { local host=$1; shift; curl -s -o /dev/null -w '%{http_code}' -H "Host: $host" "$@" || true; }
# conditions <kind/name>: "Type=Status (reason: message)" per condition, for a failure message
conditions() {
    k get "$1" -o jsonpath='{range .status.conditions[*]}{.type}={.status} ({.reason}: {.message}){"\n"}{end}' 2>/dev/null | tr -d '\r'
}
# wait_ready <kind/name> <seconds>
wait_ready() {
    k wait --for=condition=Ready "$1" --timeout="${2}s" >/dev/null 2>&1 \
        || fail "$1 not Ready in ${2}s:
$(conditions "$1")"
}
