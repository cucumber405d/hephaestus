# Shared helpers of the 26 cluster scripts (sourced).
NS=hephaestus-26
CLUSTER=hephaestus
INGRESS="${INGRESS:-http://127.0.0.1}"
DOMAIN=hephaestus-26.knative.localtest.me
# Full resource names: short names like "ksvc" or "service" are ambiguous right after the CRDs appear (lesson of 25)
KSVC=services.serving.knative.dev

k() { MSYS_NO_PATHCONV=1 kubectl -n "$NS" "$@"; }
ok() { echo "ok    $*"; }
fail() { echo "FAIL  $*" >&2; exit 1; }
now() { date +%s; }
# pods_of <ksvc>: number of pods of the service, terminating ones included (they still serve until gone)
pods_of() { k get pods -l "serving.knative.dev/service=$1" -o name 2>/dev/null | grep -c . || true; }
# wait_zero <ksvc> <seconds>: no pod of the service is left — the next request is a cold start
wait_zero() {
    local deadline=$(( $(now) + $2 ))
    until [ "$(pods_of "$1")" = 0 ]; do
        [ "$(now)" -lt "$deadline" ] || fail "$1 still has pods after $2 s"
        sleep 2
    done
}
# wait_ready <ksvc> <seconds>
wait_ready() { k wait --for=condition=Ready "$KSVC/$1" --timeout="${2}s" >/dev/null || fail "$1 not Ready in $2 s"; }
# timed_get <host> <path>: "<status> <seconds>" through the platform Gateway
timed_get() { curl -s -o /dev/null -m 120 -w '%{http_code} %{time_total}' -H "Host: $1" "$INGRESS$2" || true; }
