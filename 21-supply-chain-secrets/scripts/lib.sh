# Shared helpers of the 21 cluster scripts (sourced). Secrets never reach stdout/stderr: tokens and keys live in
# files under a private temp directory ($PRIV, mode 700, removed on exit) and travel to curl and containers as files.
NS=hephaestus-21
BAO_NS=openbao
BAO_POD=openbao-0
BAO_PORT="${BAO_PORT:-8200}"
COSIGN_IMAGE="${COSIGN_IMAGE:-ghcr.io/sigstore/cosign/cosign:v2.6.1}"
TRIVY_IMAGE="${TRIVY_IMAGE:-aquasec/trivy:0.67.2}"
KYVERNO_CLI_IMAGE="${KYVERNO_CLI_IMAGE:-ghcr.io/kyverno/kyverno-cli:v1.20.0}"
CURL_IMAGE="${CURL_IMAGE:-curlimages/curl:8.17.0}"
INGRESS="${INGRESS:-http://127.0.0.1}"
HOST=secure-shop-21.localtest.me
REGISTRY_HOST=localhost:5001          # pushes from the host
REGISTRY_CLUSTER=kind-registry:5000   # nodes, pods, tool containers on network kind

k() { MSYS_NO_PATHCONV=1 kubectl -n "$NS" "$@"; }
ok() { echo "ok    $*"; }
fail() { echo "FAIL  $*" >&2; exit 1; }
now() { date +%s; }
# Docker Desktop on Windows wants C:/... for bind mounts; pwd -W gives that in Git Bash, plain pwd elsewhere
hostpath() { (cd "$1" && { pwd -W 2>/dev/null || pwd; }); }

PRIV=$(mktemp -d); chmod 700 "$PRIV"
# Git Bash: a C:/... path that bash, curl (@file), kubectl (--from-file) and docker (--env-file) all read
if command -v cygpath >/dev/null 2>&1; then PRIV=$(cygpath -m "$PRIV"); fi
cleanup_lib() { [ -z "${BAO_PF_PID:-}" ] || kill "$BAO_PF_PID" 2>/dev/null || true; rm -rf "$PRIV"; }
trap cleanup_lib EXIT   # scripts with their own EXIT trap call cleanup_lib in it

# --- OpenBao over its HTTP API (port-forward to the pod: it answers while sealed, the Service may not) ---------
bao_forward() {
    [ -z "${BAO_PF_PID:-}" ] || return 0
    # Tool containers reach it as host.docker.internal: Docker Desktop (Windows, macOS) forwards that to the host's
    # loopback, so 127.0.0.1 is enough there (no listening port on the network, no firewall prompt); on Linux
    # host.docker.internal is the bridge gateway, which needs a listener on all interfaces
    local address=127.0.0.1
    [ "$(uname -s)" != Linux ] || address=0.0.0.0
    MSYS_NO_PATHCONV=1 kubectl -n "$BAO_NS" port-forward --address "$address" "pod/$BAO_POD" "$BAO_PORT:8200" \
        > "$PRIV/pf.log" 2>&1 &
    BAO_PF_PID=$!
    local i
    for i in $(seq 1 30); do
        curl -s -o /dev/null "http://127.0.0.1:$BAO_PORT/v1/sys/seal-status" && return 0
        sleep 1
    done
    fail "no port-forward to OpenBao ($(cat "$PRIV/pf.log"))"
}
# bao_api <method> <path> [token-file]: JSON body on stdin for PUT/POST; prints the response body (may be secret:
# callers redirect it to a file under $PRIV, never to the terminal); returns non-zero on HTTP >= 400
bao_api() {
    local method="$1" path="$2" token="${3:-$PRIV/root-token}" code
    bao_forward
    local args=(-s -o "$PRIV/resp" -w '%{http_code}' -X "$method" "http://127.0.0.1:$BAO_PORT/v1/$path")
    [ ! -f "$token" ] || { printf 'X-Vault-Token: %s\n' "$(cat "$token")" > "$PRIV/hdr"; args+=(-H "@$PRIV/hdr"); }
    case "$method" in PUT|POST) args+=(-H 'Content-Type: application/json' --data-binary @-) ;; esac
    code=$(curl "${args[@]}") || code=000
    cat "$PRIV/resp"
    [ "$code" -lt 400 ] 2>/dev/null
}
# json <python expression on d>: reads JSON on stdin, prints the expression (for non-secret fields)
json() { python3 -c "import json, sys; d = json.load(sys.stdin); print($1)" | tr -d '\r'; }
# root token and unseal key from Secret openbao-init into $PRIV (never printed)
bao_load_init() {
    MSYS_NO_PATHCONV=1 kubectl -n "$BAO_NS" get secret openbao-init -o jsonpath='{.data.root-token}' \
        | base64 -d > "$PRIV/root-token"
    MSYS_NO_PATHCONV=1 kubectl -n "$BAO_NS" get secret openbao-init -o jsonpath='{.data.unseal-key}' \
        | base64 -d > "$PRIV/unseal-key"
    [ -s "$PRIV/root-token" ] && [ -s "$PRIV/unseal-key" ]
}
# secret_values: every secret value of 21, one per line (for scripts/test/no-secrets-in-output.sh)
secret_values() {
    bao_load_init
    cat "$PRIV/root-token"; echo; cat "$PRIV/unseal-key"; echo
    bao_api GET secret/data/hephaestus-21/oauth2 | json '"\n".join(d["data"]["data"].values())'
    bao_api GET secret/data/hephaestus-21/users | json '"\n".join(d["data"]["data"].values())'
}
# cosign_token: a 30-minute token with policy cosign-21 into $PRIV/cosign.env (VAULT_ADDR, VAULT_TOKEN for cosign)
cosign_token() {
    bao_load_init
    echo '{"policies":["cosign-21"],"ttl":"30m"}' | bao_api POST auth/token/create > "$PRIV/token.json" \
        || fail "token for cosign"
    { echo "VAULT_ADDR=http://host.docker.internal:$BAO_PORT"
      echo "VAULT_TOKEN=$(json 'd["auth"]["client_token"]' < "$PRIV/token.json")"; } > "$PRIV/cosign.env"
    rm -f "$PRIV/token.json"
}

# pod_output <name> <overrides JSON>: runs a one-shot curl pod in hephaestus-21 to completion and prints its log
# ("kubectl run -i" can miss the output of a container that ends before the attach)
pod_output() {
    k delete pod "$1" --ignore-not-found >/dev/null 2>&1 || true
    k run "$1" --restart=Never --image="$CURL_IMAGE" --overrides="$2" >/dev/null
    k wait --for=jsonpath='{.status.phase}'=Succeeded "pod/$1" --timeout=120s >/dev/null 2>&1 \
        || k wait --for=jsonpath='{.status.phase}'=Failed "pod/$1" --timeout=5s >/dev/null 2>&1 || true
    k logs "$1" 2>/dev/null | tr -d '\r'
    k delete pod "$1" --wait=false >/dev/null 2>&1 || true
}

# registry_digest <repository> <tag>: the digest the local registry serves for a tag (what a node will pull)
registry_digest() {
    curl -s -I -H 'Accept: application/vnd.oci.image.index.v1+json, application/vnd.oci.image.manifest.v1+json, application/vnd.docker.distribution.manifest.list.v2+json, application/vnd.docker.distribution.manifest.v2+json' \
        "http://$REGISTRY_HOST/v2/$1/manifests/$2" | tr -d '\r' | sed -n 's/^[Dd]ocker-[Cc]ontent-[Dd]igest: //p'
}

# --- tools in containers on network kind (they reach kind-registry:5000 and, through the host, OpenBao) ------
# tool <image> <args...>: working directory = 21-supply-chain-secrets mounted at /w
tool() {
    local image="$1"; shift
    MSYS_NO_PATHCONV=1 docker run --rm --network kind --add-host host.docker.internal:host-gateway \
        -v "$(hostpath "$(dirname "${BASH_SOURCE[0]}")/..")":/w -w /w "$image" "$@"
}
# cosign <args...>: with the signing token (cosign_token first) or COSIGN_ENV_FILE
cosign() {
    MSYS_NO_PATHCONV=1 docker run --rm --network kind --add-host host.docker.internal:host-gateway \
        --env-file "${COSIGN_ENV_FILE:-$PRIV/cosign.env}" -v "$(hostpath "$(dirname "${BASH_SOURCE[0]}")/..")":/w -w /w \
        "$COSIGN_IMAGE" "$@"
}
