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

# --- experiments ---------------------------------------------------------------------------------------------------
MECHANISMS="r4j sccb spring"
CHAOS_APPLIED=()

require_chaos_mesh() {
    kubectl get crd networkchaos.chaos-mesh.org >/dev/null 2>&1 \
        || fail "Chaos Mesh is not installed (profile chaos: platform/bootstrap.sh chaos <branch>)"
}
# supported <Kind>: chaos/capability.txt (scripts/capability.sh) says this cluster can do it
supported() { grep -Eq "^$1 +supported" chaos/capability.txt 2>/dev/null; }

# probe: a curl pod inside the namespace; requests go from there, not through the ingress, so a fault of the ingress
# path is never mistaken for a fault of the services
probe() {
    if ! k get pod probe >/dev/null 2>&1; then
        k run probe --image="$CURL_IMAGE" --restart=Never --labels=app.kubernetes.io/name=probe --command -- sleep 86400 >/dev/null
    fi
    k wait --for=condition=Ready pod/probe --timeout=120s >/dev/null
}
# fetch <url>: body, then a last line "<status> <seconds>"
fetch() { k exec probe -- curl -s -m 20 -w '\n%{http_code} %{time_total}' "$1" 2>/dev/null | tr -d '\r' || true; }

# ask <mechanism> <sku>: sets STATUS, SOURCE (live|cache|-), MILLIS
ask() {
    local out last
    out=$(fetch "http://inventory/api/supply/$1/$2")
    last=$(echo "$out" | tail -1)
    STATUS=${last%% *}
    MILLIS=$(awk -v s="${last##* }" 'BEGIN { printf "%d", s * 1000 }')
    SOURCE=$(echo "$out" | sed -n 's/.*"source":"\([a-z]*\)".*/\1/p' | head -1)
    SOURCE=${SOURCE:--}
}
# calls: offer calls that reached the Supplier so far
calls() { fetch http://supplier/admin/stats | sed -n 's/.*"offerCalls":\([0-9]*\).*/\1/p' | head -1; }

# fresh: new Inventory and Supplier pods, then warm. Inventory: every circuit breaker starts with an empty window (the
# breakers keep the last 10 calls; failures left from an earlier experiment would open them after 2 calls instead of
# 10, and one experiment's numbers would depend on the one before). Supplier: a clean network namespace, should a
# forced cleanup (remove_chaos) have left Chaos Mesh's traffic rules behind.
fresh() {
    k delete pod -l 'app.kubernetes.io/name in (inventory,supplier)' --wait=false >/dev/null
    sleep 2
    k rollout status deploy/supplier deploy/inventory --timeout=180s >/dev/null
    k wait --for=condition=Ready pod -l 'app.kubernetes.io/name in (inventory,supplier)' --timeout=180s >/dev/null
    warm
}

# warm: every mechanism answers live once (breakers closed, cache filled); waits out a breaker left open (10 s)
warm() {
    local deadline=$(( $(now) + 90 )) m all
    while :; do
        all=true
        for m in $MECHANISMS; do
            ask "$m" ANVIL-01
            [ "$STATUS" = 200 ] && [ "$SOURCE" = live ] || all=false
        done
        $all && return 0
        [ "$(now)" -lt "$deadline" ] || fail "warm-up: not every mechanism answers live (last: $STATUS $SOURCE)"
        sleep 3
    done
}

# apply_chaos <file>: applies an experiment, removed again by remove_all (trap) whatever happens
apply_chaos() {
    local file=$1 kind name
    kind=$(sed -n 's/^kind: //p' "$file" | head -1 | tr -d '\r')
    name=$(sed -n 's/^  name: //p' "$file" | head -1 | tr -d '\r')
    supported "$kind" || fail "$kind is unsupported on this cluster (chaos/capability.txt)"
    CHAOS_APPLIED+=("$file")
    k apply -f "$file" >/dev/null
    if [ "$kind" != Workflow ]; then
        k wait --for=condition=AllInjected "$(echo "$kind" | tr '[:upper:]' '[:lower:]')/$name" --timeout=60s >/dev/null \
            || fail "$name was not injected"
    fi
    [ "${CHAOS_FAIL_ON_PURPOSE:-0}" != 1 ] || fail "failing on purpose after injecting $name (CHAOS_FAIL_ON_PURPOSE=1)"
}
# remove_chaos <file>: deletes an experiment and waits up to 60 s for Chaos Mesh to recover the pods; an experiment
# whose recovery hangs (its finalizer never completes) is force-cleaned, so a script never blocks on it
remove_chaos() {
    local file=$1 kind name deadline
    kind=$(sed -n 's/^kind: //p' "$file" | head -1 | tr -d '\r' | tr '[:upper:]' '[:lower:]')
    name=$(sed -n 's/^  name: //p' "$file" | head -1 | tr -d '\r')
    k delete "$kind/$name" --ignore-not-found --wait=false >/dev/null 2>&1 || true
    deadline=$(( $(now) + 60 ))
    while k get "$kind/$name" >/dev/null 2>&1; do
        if [ "$(now)" -ge "$deadline" ]; then
            echo "      $name did not go away in 60 s: forcing (chaos-mesh.chaos-mesh.org/cleanFinalizer=forced)" >&2
            k annotate "$kind/$name" chaos-mesh.chaos-mesh.org/cleanFinalizer=forced --overwrite >/dev/null 2>&1 || true
            sleep 5
            k get "$kind/$name" >/dev/null 2>&1 \
                && k patch "$kind/$name" --type=merge -p '{"metadata":{"finalizers":[]}}' >/dev/null 2>&1 || true
            break
        fi
        sleep 2
    done
}
remove_all() {
    local f
    for f in "${CHAOS_APPLIED[@]}"; do remove_chaos "$f"; done
    CHAOS_APPLIED=()
}
