# Shared helpers of the 21 cluster scripts (sourced). Secrets never reach stdout/stderr: tokens and keys live in
# files under a private temp directory ($PRIV, mode 700, removed on exit) and travel to curl and containers as files.
NS=hephaestus-21
BAO_NS=openbao
BAO_POD=openbao-0
# a free local port per run: a port-forward left over by an earlier run (on Windows, killing the Git Bash side can
# leave kubectl.exe alive) would keep a fixed port taken
BAO_PORT="${BAO_PORT:-$(python3 -c 'import socket; s = socket.socket(); s.bind(("127.0.0.1", 0)); print(s.getsockname()[1])' | tr -d '\r')}"
COSIGN_IMAGE="${COSIGN_IMAGE:-ghcr.io/sigstore/cosign/cosign:v2.6.1}"
TRIVY_IMAGE="${TRIVY_IMAGE:-aquasec/trivy:0.67.2}"
KYVERNO_CLI_IMAGE="${KYVERNO_CLI_IMAGE:-ghcr.io/kyverno/kyverno-cli:v1.20.0}"
CURL_IMAGE="${CURL_IMAGE:-curlimages/curl:8.17.0}"
INGRESS="${INGRESS:-http://127.0.0.1}"
HOST=secure-shop-21.localtest.me
REGISTRY_HOST="${REGISTRY_HOST:-localhost:5001}"   # pushes from the host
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
cleanup_lib() {
    # OpenBao tokens are short-lived anyway (30 min); revoked so that a leaked copy is worthless at once
    local t
    if [ -n "${BAO_PF_PID:-}" ]; then
        for t in "$PRIV"/token-*; do
            case "$t" in *.at) continue ;; esac
            [ -s "$t" ] || continue
            printf 'X-Vault-Token: %s\n' "$(cat "$t")" > "$PRIV/revoke-hdr"
            curl -s -o /dev/null -X POST -H "@$PRIV/revoke-hdr" "http://127.0.0.1:$BAO_PORT/v1/auth/token/revoke-self" || true
        done
    fi
    bao_forward_stop
    rm -rf "$PRIV"
}
# bao_forward_stop: ends the port-forward to OpenBao (Git Bash: also the native kubectl.exe behind the background
# job, by its Windows pid); the next bao_api starts a new one - after the OpenBao pod was replaced, say
bao_forward_stop() {
    [ -n "${BAO_PF_PID:-}" ] || return 0
    [ ! -r "/proc/$BAO_PF_PID/winpid" ] || taskkill //F //PID "$(cat "/proc/$BAO_PF_PID/winpid")" >/dev/null 2>&1 || true
    kill "$BAO_PF_PID" 2>/dev/null || true
    BAO_PF_PID=""
}
trap cleanup_lib EXIT   # scripts with their own EXIT trap call cleanup_lib in it

# --- OpenBao over its HTTP API (port-forward to the pod: it answers while sealed, the Service may not) ---------
bao_forward() {
    [ -z "${BAO_PF_PID:-}" ] || return 0
    # Tool containers reach it as host.docker.internal: Docker Desktop (Windows, macOS) forwards that to the host's
    # loopback, so 127.0.0.1 is enough there (no listening port on the network, no firewall prompt); on Linux
    # host.docker.internal (host-gateway) is the gateway of Docker's default bridge: listen there too, not on every
    # interface of the laptop
    local address=127.0.0.1 bridge
    if [ "$(uname -s)" = Linux ]; then
        bridge=$(docker network inspect bridge -f '{{range .IPAM.Config}}{{.Gateway}} {{end}}' 2>/dev/null \
            | tr ' ' '\n' | grep -m1 -E '^[0-9]+(\.[0-9]+){3}$' || true)
        address="127.0.0.1,${bridge:-0.0.0.0}"
        [ -n "$bridge" ] || address=0.0.0.0
    fi
    MSYS_NO_PATHCONV=1 kubectl -n "$BAO_NS" port-forward --address "$address" "pod/$BAO_POD" "$BAO_PORT:8200" \
        > "$PRIV/pf.log" 2>&1 &
    BAO_PF_PID=$!
    local i
    for _ in $(seq 1 30); do
        # our forward must be the one answering: a kubectl that could not listen (port taken, e.g. by a stale
        # forward of an earlier run) ends at once, while the other listener answers
        if curl -s -o /dev/null "http://127.0.0.1:$BAO_PORT/v1/sys/seal-status"; then
            sleep 1
            kill -0 "$BAO_PF_PID" 2>/dev/null && return 0
            break
        fi
        kill -0 "$BAO_PF_PID" 2>/dev/null || break
        sleep 1
    done
    fail "the port-forward to OpenBao did not start or ended (port $BAO_PORT taken by another process?): $(cat "$PRIV/pf.log")"
}
# bao_api <method> <path> [token-file]: JSON body on stdin for PUT/POST; prints the response body (may be secret:
# callers redirect it to a file under $PRIV, never to the terminal); returns non-zero on HTTP >= 400
bao_api() {
    local method="$1" path="$2" token="${3:-$PRIV/token-openbao-operator-21}" code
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
# bao_unsealed: fails with the fix when OpenBao is sealed. It unseals itself at every start with the key in Secret
# openbao/openbao-seal (static seal); sealed means that key is gone or not the one the store was sealed with
# (External Secrets then keeps the last values and only reports SecretSyncedError)
bao_unsealed() {
    bao_forward   # here, not in the pipeline below: its failure must stop the script with its own message
    [ "$(bao_api GET sys/seal-status none | json 'd["sealed"]')" = False ] \
        || fail "OpenBao is sealed or unreachable: is Secret $BAO_NS/openbao-seal intact? (docs/start.md, the seal key)"
}
# bao_wait_unsealed <seconds>: polls until OpenBao is initialized and unsealed (right after its pod is Ready it may
# still be initialising itself), then fails like bao_unsealed
bao_wait_unsealed() {
    local deadline=$(( $(now) + $1 ))
    bao_forward
    until [ "$(bao_api GET sys/seal-status none | json 'str(d["initialized"]) + "/" + str(d["sealed"])' 2>/dev/null)" = True/False ]; do
        [ "$(now)" -lt "$deadline" ] || bao_unsealed
        sleep 2
    done
}
# bao_login <role> <serviceaccount>: an OpenBao token of a Kubernetes auth role into $PRIV/token-<role>, logged in
# with a short ServiceAccount token of hephaestus-21 (neither is printed). No root token exists: self-initialization
# revoked it. Call it in the script's own shell (not inside $(...)): it may start the port-forward.
bao_login() {
    local role="$1" sa="$2"
    # reused while fresh: the token lives 30 min, a longer script (a cold e2e run) logs in again after 20
    if [ -s "$PRIV/token-$role" ] && [ "$(( $(now) - $(cat "$PRIV/token-$role.at" 2>/dev/null || echo 0) ))" -lt 1200 ]; then
        return 0
    fi
    bao_unsealed
    k create token "$sa" --duration=30m > "$PRIV/jwt" 2> "$PRIV/jwt.err" \
        || fail "no token for ServiceAccount $NS/$sa ($(head -1 "$PRIV/jwt.err")): missing? apply 21's manifests first (scripts/deploy-local.sh)"
    python3 -c 'import json, sys; print(json.dumps({"role": sys.argv[1], "jwt": open(sys.argv[2]).read().strip()}))' "$role" "$PRIV/jwt" \
        | bao_api POST auth/kubernetes/login none > "$PRIV/login.json" \
        || fail "login to OpenBao as $role refused: $(json 'd.get("errors")' < "$PRIV/login.json" 2>/dev/null)"
    json 'd["auth"]["client_token"]' < "$PRIV/login.json" | tr -d '\n' > "$PRIV/token-$role"
    now > "$PRIV/token-$role.at"
    rm -f "$PRIV/jwt" "$PRIV/login.json"
}
bao_operator() { bao_login openbao-operator-21 openbao-operator; }   # the scripts' role: KV of 21, cosign public key
# secret_values: every secret value of 21, one per line (for scripts/test/no-secrets-in-output.sh)
secret_values() {
    bao_operator
    MSYS_NO_PATHCONV=1 kubectl -n "$BAO_NS" get secret openbao-seal -o jsonpath='{.data.key}' | base64 -d; echo
    bao_api GET secret/data/hephaestus-21/oauth2 | json '"\n".join(d["data"]["data"].values())'
    bao_api GET secret/data/hephaestus-21/users | json '"\n".join(d["data"]["data"].values())'
    # the Keycloak admin password (operator's Secret; the rotation drill uses it)
    MSYS_NO_PATHCONV=1 kubectl -n keycloak get secret keycloak-initial-admin -o jsonpath='{.data.password}' 2>/dev/null \
        | base64 -d 2>/dev/null || true
    echo
}
# cosign_token: a 30-minute token of role cosign-21 (ServiceAccount cosign-signer) into $PRIV/cosign.env
# (VAULT_ADDR, VAULT_TOKEN for cosign's hashivault://)
cosign_token() {
    bao_login cosign-21 cosign-signer
    { echo "VAULT_ADDR=http://host.docker.internal:$BAO_PORT"
      echo "VAULT_TOKEN=$(cat "$PRIV/token-cosign-21")"; } > "$PRIV/cosign.env"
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

# registry_tag <reference by digest> <tag>: points a tag of the same repository at that digest (Registry API: the
# manifest read by digest is put back under the tag)
registry_tag() {
    local path="${1#"$REGISTRY_CLUSTER"/}" type
    curl -s -D "$PRIV/manifest.hdr" -o "$PRIV/manifest" -H 'Accept: application/vnd.oci.image.index.v1+json, application/vnd.oci.image.manifest.v1+json, application/vnd.docker.distribution.manifest.list.v2+json, application/vnd.docker.distribution.manifest.v2+json' \
        "http://$REGISTRY_HOST/v2/${path%@*}/manifests/${path#*@}"
    type=$(tr -d '\r' < "$PRIV/manifest.hdr" | sed -n 's/^[Cc]ontent-[Tt]ype: //p')
    [ "$(curl -s -o /dev/null -w '%{http_code}' -X PUT -H "Content-Type: $type" --data-binary "@$PRIV/manifest" \
        "http://$REGISTRY_HOST/v2/${path%@*}/manifests/$2")" = 201 ]
}

# --- the shop from the host --------------------------------------------------------------------------------
# *.localtest.me is 127.0.0.1 in public DNS, but some resolvers (routers with DNS-rebinding protection) drop such
# answers: curl is told directly, for the shop and Keycloak, on ports 80 and 443
web() {
    curl --resolve "$HOST:80:127.0.0.1" --resolve "$HOST:443:127.0.0.1" \
        --resolve keycloak.localtest.me:80:127.0.0.1 "$@"
}
BASE="http://$HOST"
KEYCLOAK=http://keycloak.localtest.me
# login_alice <cookie jar>: alice through the BFF (Authorization Code + PKCE), her password from OpenBao (never printed)
login_alice() {
    local jar="$1" to_keycloak form_action back
    bao_operator
    # no trailing newline: curl's --data-urlencode name@file sends the file as it is
    bao_api GET secret/data/hephaestus-21/users | json 'd["data"]["data"]["alice"]' | tr -d '\n' > "$PRIV/alice.pw"
    to_keycloak=$(web -s -b "$jar" -c "$jar" -o /dev/null -w '%{redirect_url}' "$BASE/oauth2/authorization/keycloak")
    case "$to_keycloak" in "$KEYCLOAK"/realms/hephaestus-21/*) ;; *) fail "login_alice: no redirect to realm hephaestus-21: $to_keycloak" ;; esac
    form_action=$(web -s -b "$jar" -c "$jar" "$to_keycloak" | grep -o 'action="[^"]*"' | sed -n 1p | sed 's/^action="//; s/"$//; s/&amp;/\&/g')
    [ -n "$form_action" ] || fail "login_alice: no login form at Keycloak"
    back=$(web -s -b "$jar" -c "$jar" -o /dev/null -w '%{redirect_url}' --data-urlencode username=alice \
        --data-urlencode "password@$PRIV/alice.pw" --data-urlencode credentialId= "$form_action")
    case "$back" in "$BASE"/login/oauth2/code/keycloak\?*) ;; *) fail "login_alice: Keycloak did not accept alice's password from OpenBao: $back" ;; esac
    web -s -b "$jar" -c "$jar" -o /dev/null "$back"
    web -s -b "$jar" -c "$jar" "$BASE/me" | grep -q '"name":"alice"' || fail "login_alice: /me does not show alice"
}

# --- admission --------------------------------------------------------------------------------------------
# registry_has <reference by digest>: the local registry still serves it (a recreated registry starts empty)
registry_has() {
    local path="${1#"$REGISTRY_CLUSTER"/}"
    [ "$(curl -s -o /dev/null -w '%{http_code}' -I -H 'Accept: application/vnd.oci.image.index.v1+json, application/vnd.oci.image.manifest.v1+json, application/vnd.docker.distribution.manifest.list.v2+json, application/vnd.docker.distribution.manifest.v2+json' \
        "http://$REGISTRY_HOST/v2/${path%@*}/manifests/${path#*@}")" = 200 ]
}
# pub_key_id: a short id of the cosign-21 public key (target/cosign-21.pub, written by openbao-pubkey.sh): a new
# cluster has a new key, and what was signed with the old one is denied
pub_key_id() { { cat target/cosign-21.pub 2>/dev/null || true; } | sha256sum | cut -c1-16; }
# images_current: target/supply/images.txt (key=..., <module>=<reference>) was signed with today's key and the
# registry still serves every image - what SKIP_BUILD may reuse
images_current() {
    local f=target/supply/images.txt m ref
    [ -s "$f" ] && [ "$(sed -n 's/^key=//p' "$f" | tr -d '\r')" = "$(pub_key_id)" ] || return 1
    for m in inventory ordering gateway; do
        ref=$(sed -n "s/^$m=//p" "$f" | tr -d '\r')
        [ -n "$ref" ] && registry_has "$ref" || return 1
    done
}
# variant <name>: the reference of a variant image, built once per cosign-21 key (a new cluster has a new key, and a
# variant signed with the old one would be denied for the wrong reason) and rebuilt when the registry lost it
variant() {
    local ref key variants=target/supply/variants.txt
    mkdir -p target/e2e; touch "$variants"
    key=$(pub_key_id)
    [ "$(sed -n 's/^key=//p' "$variants" | tr -d '\r')" = "$key" ] || echo "key=$key" > "$variants"
    ref=$(sed -n "s/^$1=//p" "$variants" | tr -d '\r' | tail -1)
    if [ -n "$ref" ] && ! registry_has "$ref"; then
        grep -v "^$1=" "$variants" > "$PRIV/variants" || true; cp "$PRIV/variants" "$variants"; ref=""
    fi
    if [ -z "$ref" ]; then
        scripts/supply.sh inventory "--$1" > "target/e2e/variant-$1.log" 2>&1 || true
        ref=$(sed -n 's/^ref=//p' "target/e2e/variant-$1.log" | tr -d '\r')
        [ -n "$ref" ] || { tail -15 "target/e2e/variant-$1.log" >&2; fail "variant $1 not built (target/e2e/variant-$1.log)"; }
        echo "$1=$ref" >> "$variants"
    fi
    echo "$ref"
}
admit() {   # admit <image> [kubectl run args...]: server-side dry run of a pod in hephaestus-21; prints the answer
    local image="$1"; shift
    k run "admission-$(date +%s%N | tail -c 7)" --image="$image" --restart=Never --dry-run=server -o name "$@" 2>&1 \
        | tr -d '\r' || true
}

# --- tools in containers on network kind (they reach kind-registry:5000 and, through the host, OpenBao) ------
# Linux: the containers run as the caller, so what they write into target/ is the caller's (a root-owned
# trivy-cache could not be read back, a cosign as nonroot could not write its key into the caller's directory) and
# HOME is writable (cosign's Sigstore cache). Docker Desktop (Windows, macOS) maps bind-mount ownership itself.
CONTAINER_USER=()
[ "$(uname -s)" != Linux ] || CONTAINER_USER=(--user "$(id -u):$(id -g)" -e HOME=/tmp)
# tool <image> <args...>: working directory = 21-supply-chain-secrets mounted at /w
tool() {
    local image="$1"; shift
    MSYS_NO_PATHCONV=1 docker run --rm --network kind --add-host host.docker.internal:host-gateway "${CONTAINER_USER[@]}" \
        -v "$(hostpath "$(dirname "${BASH_SOURCE[0]}")/..")":/w -w /w "$image" "$@"
}
# cosign <args...>: with the signing token (cosign_token first) or COSIGN_ENV_FILE
cosign() {
    MSYS_NO_PATHCONV=1 docker run --rm --network kind --add-host host.docker.internal:host-gateway "${CONTAINER_USER[@]}" \
        --env-file "${COSIGN_ENV_FILE:-$PRIV/cosign.env}" -v "$(hostpath "$(dirname "${BASH_SOURCE[0]}")/..")":/w -w /w \
        "$COSIGN_IMAGE" "$@"
}

# --- checks shared by scripts/e2e.sh and the Gherkin scenarios of 28 ------------------------------------------
# client_credentials_code: HTTP status of a client-credentials token for ordering at Keycloak, with the client
# secret from OpenBao (Secret oauth2-clients, never printed: it goes into the pod as an env variable)
client_credentials_code() {
    pod_output token-check '{
  "spec": {"containers": [{"name": "token-check", "image": "'"$CURL_IMAGE"'",
    "env": [{"name": "SECRET", "valueFrom": {"secretKeyRef": {"name": "oauth2-clients", "key": "ordering-client-secret"}}}],
    "command": ["sh", "-c", "curl -s -o /dev/null -w %{http_code} -d grant_type=client_credentials -d client_id=ordering --data-urlencode client_secret=$SECRET http://keycloak-service.keycloak:8080/realms/hephaestus-21/protocol/openid-connect/token"]}]}}' | tail -c 3
}

# order_as_alice: alice logs in through the BFF and orders one ANVIL-01; prints the status (answer in
# target/e2e/order.json)
order_as_alice() {
    local jar="$PRIV/alice.jar" xsrf
    mkdir -p target/e2e
    login_alice "$jar"
    xsrf=$(awk '$6 == "XSRF-TOKEN" { print $7 }' "$jar")
    web -s -b "$jar" -c "$jar" -o target/e2e/order.json -w '%{http_code}' -H 'Content-Type: application/json' \
        -H "X-XSRF-TOKEN: $xsrf" -d '{"lines":[{"sku":"ANVIL-01","quantity":1}]}' "$BASE/api/orders"
}

# https_check: readiness over HTTPS, the chain verified with the CA of cert-manager; prints "host <code>" when the
# host port 443 answers, otherwise "pod <code>" (from a pod, through the gateway's Service)
https_check() {
    local code svc
    if code=$(web -s -o /dev/null -w '%{http_code}' --cacert target/hephaestus-21-ca.crt "https://$HOST/actuator/health/readiness" 2>/dev/null) \
            && [ "$code" = 200 ]; then
        echo "host $code"; return 0
    fi
    svc=$(MSYS_NO_PATHCONV=1 kubectl -n envoy-gateway-system get svc \
        -l gateway.envoyproxy.io/owning-gateway-name=supply-21,gateway.envoyproxy.io/owning-gateway-namespace=hephaestus-21 \
        -o jsonpath='{.items[0].spec.clusterIP}')
    code=$(pod_output tls-check '{
      "spec": {"volumes": [{"name": "ca", "configMap": {"name": "hephaestus-21-ca"}}],
        "containers": [{"name": "tls-check", "image": "'"$CURL_IMAGE"'", "volumeMounts": [{"name": "ca", "mountPath": "/ca"}],
        "command": ["curl", "-s", "-o", "/dev/null", "-w", "%{http_code}", "--cacert", "/ca/ca.crt",
          "--resolve", "'"$HOST"':443:'"$svc"'", "https://'"$HOST"'/actuator/health/readiness"]}]}}' | tail -c 3)
    echo "pod $code"
}

# good_image: our signed, attested Inventory image (by digest)
good_image() { sed -n 's/^inventory=//p' target/supply/images.txt | tr -d '\r'; }

# audit_report_fails: 0 when a policy report in supply-audit records audit-supply-images as fail
audit_report_fails() {
    MSYS_NO_PATHCONV=1 kubectl -n supply-audit get policyreports -o json 2>/dev/null | python3 -c 'import json, sys
items = json.load(sys.stdin)["items"]
sys.exit(0 if any(r.get("policy") == "audit-supply-images" and r.get("result") == "fail" for i in items for r in i.get("results", [])) else 1)'
}

# secret_hash, seal_hash: short hashes of Secret oauth2-clients and of the seal key - compared, never printed
secret_hash() { k get secret oauth2-clients -o jsonpath='{.data}' | sha256sum | cut -c1-16; }
seal_hash() { MSYS_NO_PATHCONV=1 kubectl -n "$BAO_NS" get secret openbao-seal -o jsonpath='{.data.key}' | sha256sum | cut -c1-16; }

# bao_restart: deletes the OpenBao pod, waits for the new one and for it to unseal itself (static seal); prints the
# seconds from Ready to unsealed. Call it in the current shell, not in $( ): it replaces the port-forward
bao_restart() {
    local uid0 uid t0
    uid0=$(MSYS_NO_PATHCONV=1 kubectl -n "$BAO_NS" get pod "$BAO_POD" -o jsonpath='{.metadata.uid}')
    bao_forward_stop
    MSYS_NO_PATHCONV=1 kubectl -n "$BAO_NS" delete pod "$BAO_POD" >/dev/null
    # the new pod, not the old one while it terminates
    for _ in $(seq 1 60); do
        uid=$(MSYS_NO_PATHCONV=1 kubectl -n "$BAO_NS" get pod "$BAO_POD" -o jsonpath='{.metadata.uid}' 2>/dev/null || true)
        [ -n "$uid" ] && [ "$uid" != "$uid0" ] && break
        sleep 2
    done
    [ -n "$uid" ] && [ "$uid" != "$uid0" ] || fail "no new OpenBao pod after the delete"
    MSYS_NO_PATHCONV=1 kubectl -n "$BAO_NS" wait --for=condition=Ready "pod/$BAO_POD" --timeout=300s >/dev/null
    t0=$(now)
    bao_forward
    until [ "$(bao_api GET sys/seal-status none | json 'd["sealed"]')" = False ]; do
        [ "$(( $(now) - t0 ))" -lt 180 ] || fail "OpenBao still sealed 180 s after its restart (static seal)"
        sleep 2
    done
    echo $(( $(now) - t0 ))
}

# externalsecret_resync: forces a sync of ExternalSecret oauth2-clients and waits for Ready
externalsecret_resync() {
    k annotate externalsecret oauth2-clients force-sync="$(date +%s%N)" --overwrite >/dev/null
    k wait --for=condition=Ready externalsecret/oauth2-clients --timeout=120s >/dev/null || fail "ExternalSecret oauth2-clients not Ready"
}

