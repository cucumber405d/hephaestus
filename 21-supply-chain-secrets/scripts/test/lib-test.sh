#!/usr/bin/env bash
# Offline tests of scripts/lib.sh against a stand-in for OpenBao and the registry (lib/stub-server.py), no cluster:
#   - a sealed OpenBao stops the scripts with the fix (run openbao-init.sh), not with a stack trace later
#   - the variant cache forgets references signed with another cosign-21 key or gone from the registry
#   - scripts/test/no-secrets-in-output.sh leaves no file with secret values behind
#   - on Linux the tool containers run as the caller (files in target/ stay theirs; cosign can write its key there)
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
# lib_run <command>: a fresh bash with lib.sh sourced, OpenBao and the registry at the stand-in, in $work (a
# BAO_PF_PID that names no process: bao_forward skips the port-forward, cleanup_lib kills nothing)
lib_run() {
    (cd "$work" && BAO_PORT="$port" REGISTRY_HOST="127.0.0.1:$port" bash -c \
        'source "$1"; BAO_PF_PID=2147483646; '"$1" _ "$HERE/../lib.sh")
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
printf '#!/usr/bin/env bash\necho "docker $*"\n' > "$work/bin/docker"; chmod +x "$work/bin/docker"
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
echo "lib test OK"
