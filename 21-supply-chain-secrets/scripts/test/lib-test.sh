#!/usr/bin/env bash
# Offline tests of scripts/lib.sh against a stand-in for OpenBao and the registry (lib/stub-server.py), no cluster:
#   - a sealed OpenBao stops the scripts with the fix (the seal key Secret, docs/start.md), not with a stack trace
#   - the variant cache forgets references signed with another cosign-21 key or gone from the registry
#   - scripts/test/no-secrets-in-output.sh leaves no file with secret values behind
#   - on Linux the tool containers run as the caller (files in target/ stay theirs; cosign can write its key there)
#   - the port-forward to OpenBao: a dead forward is noticed even when something else answers on the port; on
#     Linux it listens on loopback and the Docker bridge only (the tool containers' host.docker.internal)
#   - scripts log in to OpenBao with a ServiceAccount token (Kubernetes auth), never with a root token; a missing
#     ServiceAccount stops them with the fix; every OpenBao token is revoked when the script ends
#   - the secret values the leak check looks for: the seal key, the KV values, the Keycloak admin password
#   - openbao-pubkey.sh: the public key of cosign-21 into target/ and ConfigMap kyverno/cosign-21-pub
#   - SKIP_BUILD reuses target/supply/images.txt only when signed with today's key and still in the registry
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"   # scripts/test
fail() { echo "FAIL  $*" >&2; exit 1; }
work=$(mktemp -d); stub=""
trap '[ -z "$stub" ] || kill "$stub" 2>/dev/null || true; rm -rf "$work"' EXIT
port=$(python3 -c 'import socket; s = socket.socket(); s.bind(("127.0.0.1", 0)); print(s.getsockname()[1])')
start_stub() {   # start_stub <env...>: (re)starts the stand-in with the given environment
    [ -z "$stub" ] || { kill "$stub" 2>/dev/null || true; wait "$stub" 2>/dev/null || true; }
    env "$@" python3 "$HERE/lib/stub-server.py" "$port" & stub=$!
    for _ in $(seq 1 50); do curl -s -o /dev/null "http://127.0.0.1:$port/v1/sys/seal-status" && return 0; sleep 0.1; done
    fail "stand-in did not start"
}
export PATH="$HERE/lib:$PATH"   # kubectl: lib/kubectl (a stand-in)
export KUBECTL_LOG="$work/kubectl.log" REVOKED="$work/revoked"
# lib_run <command>: a fresh bash with lib.sh sourced, OpenBao and the registry at the stand-in, in $work (a
# BAO_PF_PID that names no process: bao_forward skips the port-forward, cleanup_lib kills nothing)
lib_run() {
    (cd "$work" && BAO_PORT="$port" REGISTRY_HOST="127.0.0.1:$port" bash -c \
        'source "$1"; [ "${REAL_PF:-}" = true ] || BAO_PF_PID=2147483646; '"$1" _ "$HERE/../lib.sh")
}

# 1. sealed OpenBao
start_stub SEALED=true
out=$(lib_run bao_unsealed 2>&1) && fail "bao_unsealed passed on a sealed OpenBao"
grep -q 'openbao-seal' <<< "$out" && grep -q 'docs/start.md' <<< "$out" || fail "sealed: the message does not name the fix: $out"
start_stub SEALED=false
lib_run bao_unsealed >/dev/null 2>&1 || fail "bao_unsealed failed on an unsealed OpenBao"
# right after its pod is Ready OpenBao may still initialise itself: bao_wait_unsealed polls, then fails with the fix
lib_run 'bao_wait_unsealed 5' >/dev/null 2>&1 || fail "bao_wait_unsealed failed on an unsealed OpenBao"
start_stub SEALED=true
t0=$(date +%s); out=$(lib_run 'bao_wait_unsealed 3' 2>&1) && fail "bao_wait_unsealed passed on a sealed OpenBao"
[ "$(( $(date +%s) - t0 ))" -ge 3 ] || fail "bao_wait_unsealed gave up before its timeout"
grep -q 'openbao-seal' <<< "$out" || fail "bao_wait_unsealed: no fix named: $out"
start_stub SEALED=false
echo "ok    sealed OpenBao: stops with the fix (at once, or after waiting for self-initialization)"

# 2. variant cache
digest_old=sha256:$(printf '1%.0s' $(seq 64)); digest_new=sha256:$(printf '2%.0s' $(seq 64))
mkdir -p "$work/scripts" "$work/target/supply"
printf '#!/usr/bin/env bash\necho "ref=kind-registry:5000/hephaestus/supply-inventory@%s"\n' "$digest_new" > "$work/scripts/supply.sh"
chmod +x "$work/scripts/supply.sh"
echo PUBLIC-KEY-A > "$work/target/cosign-21.pub"
start_stub SEALED=false "KNOWN=$digest_old,$digest_new"
[ "$(lib_run 'variant unsigned')" = "kind-registry:5000/hephaestus/supply-inventory@$digest_new" ] || fail "variant not built"
echo "unsigned=kind-registry:5000/hephaestus/supply-inventory@$digest_old" >> "$work/target/supply/variants.txt"
sed -i "/@$digest_new/d" "$work/target/supply/variants.txt"
[ "$(lib_run 'variant unsigned')" = "kind-registry:5000/hephaestus/supply-inventory@$digest_old" ] \
    || fail "cached variant not reused with the same key and registry"
echo PUBLIC-KEY-B > "$work/target/cosign-21.pub"
[ "$(lib_run 'variant unsigned')" = "kind-registry:5000/hephaestus/supply-inventory@$digest_new" ] \
    || fail "variant cached under another cosign-21 key reused"
sed -i "s/@$digest_new/@$digest_old/" "$work/target/supply/variants.txt"
start_stub SEALED=false "KNOWN=$digest_new"
[ "$(lib_run 'variant unsigned')" = "kind-registry:5000/hephaestus/supply-inventory@$digest_new" ] \
    || fail "variant gone from the registry reused"
echo "ok    variant cache: rebuilt after a new key or an emptied registry"

# 3. no-secrets-in-output.sh with secret values from the cluster: its file of values is removed
mkdir -p "$work/tmp" "$work/fake/test"
cp "$HERE/no-secrets-in-output.sh" "$work/fake/test/"
cat > "$work/fake/lib.sh" <<'LIB'
PRIV=$(mktemp -d)
cleanup_lib() { rm -rf "$PRIV"; }
trap cleanup_lib EXIT
secret_values() { echo Zq8xK2pLw9-planted; }
LIB
echo clean > "$work/clean.txt"
TMPDIR="$work/tmp" "$work/fake/test/no-secrets-in-output.sh" "$work/clean.txt" >/dev/null
left=$(grep -rl Zq8xK2pLw9-planted "$work/tmp" || true)
[ -z "$left" ] || fail "no-secrets-in-output.sh left secret values in: $left"
echo "ok    no-secrets-in-output.sh leaves no secret values behind"
# 4. tool containers as the caller on Linux (docker replaced by a stub that prints its arguments)
mkdir -p "$work/bin"
cat > "$work/bin/docker" <<'DOCKER'
#!/usr/bin/env bash
case "$*" in "network inspect bridge"*) echo "fc00:f853:ccd:e793::1 172.17.0.1 " ;; *) echo "docker $*" ;; esac
DOCKER
chmod +x "$work/bin/docker"
echo "VAULT_ADDR=x" > "$work/cosign.env"
for call in 'tool some/image:1 version' 'COSIGN_ENV_FILE=$PWD/cosign.env cosign version'; do
    args=$(PATH="$work/bin:$PATH" lib_run "$call")
    if [ "$(uname -s)" = Linux ]; then
        grep -q -- "--user $(id -u):$(id -g) " <<< "$args" || fail "$call: not run as the caller on Linux: $args"
        grep -q -- "-e HOME=/tmp " <<< "$args" || fail "$call: no writable HOME for the caller: $args"
    else
        grep -q -- '--user' <<< "$args" && fail "$call: --user outside Linux: $args"
    fi
done
echo "ok    tool containers run as the caller on Linux"
# 5. a port-forward that ends at once while another process answers on the port (a stale forward)
start_stub SEALED=false
out=$(KUBECTL_MODE=pf-dies REAL_PF=true lib_run bao_forward 2>&1) && fail "bao_forward accepted a stale listener: $out"
grep -q 'port-forward' <<< "$out" || fail "stale listener: the message does not say what ended: $out"
echo "ok    a dead port-forward is noticed although the port answers"

# 5b. without BAO_PORT the scripts pick a free port (a forward left over by an earlier run keeps 8200 taken)
python3 -c 'import socket, time
s = socket.socket(); s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
try:
    s.bind(("127.0.0.1", 8200)); s.listen()
except OSError:
    pass   # taken already: just as good
time.sleep(30)' & holder=$!
sleep 1
chosen=$(cd "$work" && env -u BAO_PORT bash -c 'source "$1"; echo "$BAO_PORT"' _ "$HERE/../lib.sh")
kill "$holder" 2>/dev/null || true
[ "$chosen" != 8200 ] && python3 -c 'import socket, sys; socket.socket().bind(("127.0.0.1", int(sys.argv[1])))' "$chosen" 2>/dev/null \
    || fail "BAO_PORT unset: '$chosen' is not a free port"
echo "ok    without BAO_PORT a free port ($chosen)"

# 6. where the forward listens
: > "$KUBECTL_LOG"
PATH="$work/bin:$PATH" REAL_PF=true lib_run bao_forward >/dev/null 2>&1 || fail "bao_forward failed with a live forward"
address=$(grep -o -- '--address [^ ]*' "$KUBECTL_LOG" | cut -d' ' -f2)
if [ "$(uname -s)" = Linux ]; then want=127.0.0.1,172.17.0.1; else want=127.0.0.1; fi
[ "$address" = "$want" ] || fail "port-forward listens on '$address', want $want"
echo "ok    port-forward listens on $want"

# 7. login with a ServiceAccount token, the role named; without the ServiceAccount: the fix, no trace
: > "$KUBECTL_LOG"; : > "$work/logins"
start_stub SEALED=false "LOGINS=$work/logins"
lib_run 'bao_login openbao-operator-21 openbao-operator; grep -qx s.openbao-operator-21-token "$PRIV/token-openbao-operator-21"' \
    || fail "bao_login wrote no token of role openbao-operator-21"
grep -qx 'openbao-operator-21 jwt-of-openbao-operator' "$work/logins" || fail "login did not name role and ServiceAccount token: $(cat "$work/logins")"
grep -q 'create token openbao-operator' "$KUBECTL_LOG" || fail "no kubectl create token"
out=$(KUBECTL_MODE=no-sa lib_run 'bao_login openbao-operator-21 openbao-operator' 2>&1) && fail "login without ServiceAccount passed"
grep -q 'deploy-local.sh' <<< "$out" && ! grep -q Traceback <<< "$out" || fail "missing ServiceAccount: no fix named, or a trace: $out"
grep -q 'serviceaccounts "x" not found' <<< "$out" || fail "login: kubectl's own error is hidden: $out"
# an OpenBao token lives 30 min: a script running longer logs in again instead of failing with 403
: > "$work/logins"
lib_run 'bao_login openbao-operator-21 openbao-operator; bao_login openbao-operator-21 openbao-operator
         echo $(( $(date +%s) - 1500 )) > "$PRIV/token-openbao-operator-21.at"; bao_login openbao-operator-21 openbao-operator' >/dev/null
[ "$(grep -c openbao-operator-21 "$work/logins")" = 2 ] || fail "token reuse/renewal: $(grep -c . "$work/logins") logins, want 2 (reuse when fresh, renew after 20 min)"
echo "ok    login by ServiceAccount token; reused while fresh, renewed after 20 min; a missing ServiceAccount names the fix"

# 8. the values the leak check looks for, no root token among them; tokens revoked at exit
values=$(lib_run secret_values)
for v in seal-key-of-the-stand-in-32-bytes ordering-secret-of-the-stand-in alice-password-of-the-stand-in \
        keycloak-admin-password-of-the-stand-in; do
    grep -qx -- "$v" <<< "$values" || fail "secret_values lacks a value ($v is the stand-in's name for it)"
done
grep -qi root <<< "$values" && fail "secret_values still looks for a root token"
echo "ok    secret_values: seal key, KV values, Keycloak admin password"
: > "$REVOKED"; : > "$work/logins"
lib_run 'cosign_token; grep -q "^VAULT_TOKEN=s.cosign-21-token$" "$PRIV/cosign.env"' || fail "cosign_token wrote no token of role cosign-21"
grep -qx 'cosign-21 jwt-of-cosign-signer' "$work/logins" || fail "cosign_token did not log in as cosign-signer: $(cat "$work/logins")"
grep -qx s.cosign-21-token "$REVOKED" || fail "the cosign token was not revoked at exit"
: > "$REVOKED"
lib_run 'bao_login openbao-operator-21 openbao-operator' >/dev/null
grep -qx s.openbao-operator-21-token "$REVOKED" || fail "the operator token was not revoked at exit"
echo "ok    cosign and operator tokens: by role, revoked at exit"

# 9. openbao-pubkey.sh: the key file and the ConfigMap, no secret printed
mkdir -p "$work/pub/scripts"; cp "$HERE/../openbao-pubkey.sh" "$HERE/../lib.sh" "$work/pub/scripts/"
: > "$KUBECTL_LOG"
out=$(cd "$work/pub" && BAO_PORT="$port" BAO_PF_PID=2147483646 scripts/openbao-pubkey.sh 2>&1) || fail "openbao-pubkey.sh: $out"
grep -q 'BEGIN PUBLIC KEY' "$work/pub/target/cosign-21.pub" || fail "no target/cosign-21.pub"
grep -q 'create configmap cosign-21-pub' "$KUBECTL_LOG" || fail "no ConfigMap kyverno/cosign-21-pub"
grep -q 'token' <<< "$out" && grep -q 's\.' <<< "$out" && fail "openbao-pubkey.sh printed a token"
echo "ok    openbao-pubkey.sh: key file and ConfigMap"

# 10. SKIP_BUILD: images.txt only with today's key and images still in the registry
mkdir -p "$work/skip/target/supply"; echo PUBLIC-KEY-A > "$work/skip/target/cosign-21.pub"
key_a=$( (cd "$work/skip" && BAO_PORT="$port" REGISTRY_HOST="127.0.0.1:$port" bash -c 'source "$1"; pub_key_id' _ "$HERE/../lib.sh") )
{ echo "key=$key_a"; for m in inventory ordering gateway; do echo "$m=kind-registry:5000/hephaestus/supply-$m@$digest_new"; done; } \
    > "$work/skip/target/supply/images.txt"
current() { (cd "$work/skip" && BAO_PORT="$port" REGISTRY_HOST="127.0.0.1:$port" bash -c 'source "$1"; images_current' _ "$HERE/../lib.sh"); }
start_stub SEALED=false "KNOWN=$digest_new"
current || fail "images_current: a current list rejected"
start_stub SEALED=false "KNOWN=$digest_old"
current && fail "images_current: images gone from the registry accepted"
start_stub SEALED=false "KNOWN=$digest_new"
echo PUBLIC-KEY-B > "$work/skip/target/cosign-21.pub"
current && fail "images_current: a list signed with another key accepted"
echo "ok    SKIP_BUILD reuses only current images"
echo "lib test OK"
