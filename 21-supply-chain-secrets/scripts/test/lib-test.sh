#!/usr/bin/env bash
# Offline tests of scripts/lib.sh against a stand-in for OpenBao and the registry (lib/stub-server.py), no cluster:
#   - a sealed OpenBao stops the scripts with the fix (run openbao-init.sh), not with a stack trace later
#   - the variant cache forgets references signed with another cosign-21 key or gone from the registry
#   - scripts/test/no-secrets-in-output.sh leaves no file with secret values behind
#   - on Linux the tool containers run as the caller (files in target/ stay theirs; cosign can write its key there)
#   - the port-forward to OpenBao: a dead forward is noticed even when something else answers on the port; on
#     Linux it listens on loopback and the Docker bridge only (the tool containers' host.docker.internal)
#   - the secret values the leak check looks for include the Keycloak admin password; the cosign token is revoked
#   - openbao-init.sh keeps the root token and unseal key in a private file when the Secret cannot be created
#   - openbao-init.sh: the app's namespace may read the client secrets only, Keycloak's also the users' passwords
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
grep -q 'openbao-init.sh' <<< "$out" || fail "sealed: the message does not name the fix: $out"
start_stub SEALED=false
lib_run bao_unsealed >/dev/null 2>&1 || fail "bao_unsealed failed on an unsealed OpenBao"
echo "ok    sealed OpenBao: stops with the fix"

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

# 7. the values the leak check looks for; 8. the cosign token is revoked when the script ends
values=$(lib_run secret_values)
for v in s.root-token-of-the-stand-in unseal-key-of-the-stand-in ordering-secret-of-the-stand-in \
        alice-password-of-the-stand-in keycloak-admin-password-of-the-stand-in; do
    grep -qx -- "$v" <<< "$values" || fail "secret_values lacks a value ($v is the stand-in's name for it)"
done
echo "ok    secret_values: OpenBao keys, KV values, Keycloak admin password"
: > "$REVOKED"
lib_run 'cosign_token; grep -q "^VAULT_TOKEN=s.cosign-token-of-the-stand-in$" "$PRIV/cosign.env"' || fail "cosign_token wrote no token"
grep -qx s.cosign-token-of-the-stand-in "$REVOKED" || fail "the cosign token was not revoked at exit"
echo "ok    the cosign token is revoked at exit"

# 9. openbao-init.sh when Secret openbao-init cannot be created right after the init
mkdir -p "$work/init/scripts"; cp "$HERE/../openbao-init.sh" "$HERE/../lib.sh" "$work/init/scripts/"
start_stub SEALED=true INITIALIZED=false
out=$(cd "$work/init" && KUBECTL_MODE=create-fails BAO_PORT="$port" BAO_PF_PID=2147483646 scripts/openbao-init.sh 2>&1) \
    && fail "openbao-init.sh passed although the Secret was not created"
grep -q 's.root-token-of-the-stand-in' <<< "$out" && fail "openbao-init.sh printed the root token"
grep -q 'target/openbao-init.json' <<< "$out" || fail "openbao-init.sh does not say where the keys are: $out"
grep -q 's.root-token-of-the-stand-in' "$work/init/target/openbao-init.json" 2>/dev/null \
    || fail "the keys are not in target/openbao-init.json"
echo "ok    openbao-init.sh keeps the keys when the Secret cannot be created"
# 10. the OpenBao roles: the app's namespace reads the client secrets only, Keycloak's also the test users' passwords
: > "$work/requests"
start_stub SEALED=false INITIALIZED=true "REQUESTS=$work/requests"
out=$(cd "$work/init" && BAO_PORT="$port" BAO_PF_PID=2147483646 scripts/openbao-init.sh 2>&1) || fail "openbao-init.sh failed on the stand-in: $out"
python3 - "$work/requests" <<'PY2' || fail "OpenBao roles and policies of 21 (see above)"
import json, sys
calls = {}
for line in open(sys.argv[1]):
    method, path, body = line.rstrip("\n").split(" ", 2)
    calls[path] = json.loads(body) if body else {}
def role(name):
    r = calls[f"/v1/auth/kubernetes/role/{name}"]
    return r["bound_service_account_namespaces"], r["policies"]
def policy(name):
    return calls[f"/v1/sys/policies/acl/{name}"]["policy"]
assert role("openbao-reader-21") == (["hephaestus-21"], ["external-secrets-21"]), role("openbao-reader-21")
assert role("openbao-reader-21-keycloak") == (["keycloak"], ["external-secrets-21-keycloak"]), role("openbao-reader-21-keycloak")
assert "hephaestus-21/oauth2" in policy("external-secrets-21") and "users" not in policy("external-secrets-21"), policy("external-secrets-21")
assert "hephaestus-21/users" in policy("external-secrets-21-keycloak") and "hephaestus-21/oauth2" in policy("external-secrets-21-keycloak")
PY2
echo "ok    OpenBao roles: hephaestus-21 reads client secrets only, keycloak also the users' passwords"

# 11. SKIP_BUILD: images.txt only with today's key and images still in the registry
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
