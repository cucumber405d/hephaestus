#!/usr/bin/env bash
# Gate of the declarative OpenBao (plan 2026-12-05, task 1), on the stand's versions (OpenBao 2.7.3, External
# Secrets 2.15) in the scratch namespace bao-gate (gate-declarative/gate.yaml):
#   a  the seal key Secret, made once by a Password generator, holds 32 bytes
#   b  OpenBao initialized itself and is unsealed - no init call, no root token
#   c  after its pod was deleted it unseals itself again
#   d  two PushSecrets wrote two generated properties into one KV path
#   e  a value changed afterwards is not overwritten by a re-sync (IfNotExists per property)
#   f  the seal key ExternalSecret re-synced keeps the key (CreatedOnce)
# Values are compared by hash, never printed. Ends with GATE OK and removes bao-gate.
#   21-supply-chain-secrets/scripts/gate-declarative.sh
set -Eeuo pipefail
cd "$(dirname "$0")/.."   # 21-supply-chain-secrets
export BAO_NS=bao-gate BAO_POD=gate-bao-0
source scripts/lib.sh
BAO_NS=bao-gate; BAO_POD=gate-bao-0
G() { MSYS_NO_PATHCONV=1 kubectl -n bao-gate "$@"; }
trap 'echo "FAIL  line $LINENO: $BASH_COMMAND" >&2' ERR
trap 'cleanup_lib; [ "${KEEP:-false}" = true ] || { MSYS_NO_PATHCONV=1 kubectl delete namespace bao-gate --wait=false >/dev/null 2>&1; kubectl delete clusterrolebinding bao-gate-auth-delegator >/dev/null 2>&1; } || true' EXIT
hash() { sha256sum | cut -c1-16; }
seal_hash() { G get secret gate-seal -o jsonpath='{.data.key}' | base64 -d | hash; }
login_operator() {   # a token of role gate-operator into $PRIV/op-token (ServiceAccount token, never printed)
    G create token gate-operator --duration=10m > "$PRIV/jwt"
    python3 -c 'import json, sys; print(json.dumps({"role": "gate-operator", "jwt": open(sys.argv[1]).read().strip()}))' "$PRIV/jwt" \
        | bao_api POST auth/kubernetes/login none > "$PRIV/login.json" || fail "login as gate-operator: $(json 'd.get("errors")' < "$PRIV/login.json")"
    json 'd["auth"]["client_token"]' < "$PRIV/login.json" > "$PRIV/op-token"
}
pair() { bao_api GET secret/data/gate/pair "$PRIV/op-token" > "$PRIV/pair.json"; }
prop_hash() { json "d['data']['data'].get('$1', '')" < "$PRIV/pair.json" | tr -d '\n' | hash; }
has_prop() { [ "$(json "'$1' in d['data']['data']" < "$PRIV/pair.json")" = True ]; }
unsealed() { [ "$(bao_api GET sys/seal-status none | json 'str(d["initialized"]) + "/" + str(d["sealed"])')" = True/False ]; }

MSYS_NO_PATHCONV=1 kubectl apply -f scripts/gate-declarative/gate.yaml >/dev/null
for _ in $(seq 1 60); do G get secret gate-seal >/dev/null 2>&1 && break; sleep 2; done
[ "$(G get secret gate-seal -o jsonpath='{.data.key}' | base64 -d | wc -c | tr -d ' ')" = 32 ] || fail "a: seal key is not 32 bytes"
ok "a: seal key Secret made by the generator, 32 bytes"
seal0=$(seal_hash)

G wait --for=condition=Ready pod/gate-bao-0 --timeout=300s >/dev/null
bao_forward   # in this shell: started inside $(...) it would be lost and the next call would find the port taken
for _ in $(seq 1 30); do unsealed && break; sleep 2; done
unsealed || fail "b: OpenBao not initialized and unsealed by itself: $(bao_api GET sys/seal-status none)"
ok "b: OpenBao initialized itself and is unsealed (static seal, self-init)"

for _ in $(seq 1 30); do
    login_operator 2>/dev/null && pair 2>/dev/null && has_prop a && has_prop b && break
    sleep 3
done
pair || fail "d: no secret/gate/pair"
has_prop a && has_prop b || fail "d: PushSecrets did not write both properties: $(json 'list(d["data"]["data"].keys())' < "$PRIV/pair.json"); $(G get pushsecret -o jsonpath='{range .items[*]}{.metadata.name}: {.status.conditions[0].message}{"\n"}{end}')"
ok "d: two PushSecrets wrote properties a and b of secret/gate/pair"

b0=$(prop_hash b)
python3 -c 'import json, sys
d = json.load(open(sys.argv[1]))["data"]["data"]; d["a"] = "changed-by-the-gate-0123456789"
print(json.dumps({"data": d}))' "$PRIV/pair.json" | bao_api POST secret/data/gate/pair "$PRIV/op-token" >/dev/null || fail "e: write"
pair; a1=$(prop_hash a)
G annotate pushsecret gate-push-a gate-push-b force-sync="$(date +%s)" --overwrite >/dev/null
sleep 25
pair
[ "$(prop_hash a)" = "$a1" ] || fail "e: a re-sync overwrote the changed value of a (IfNotExists is not per property)"
[ "$(prop_hash b)" = "$b0" ] || fail "e: a re-sync overwrote b"
ok "e: re-sync keeps existing properties (IfNotExists per property)"

G annotate externalsecret gate-seal force-sync="$(date +%s)" --overwrite >/dev/null
sleep 10
[ "$(seal_hash)" = "$seal0" ] || fail "f: the seal key changed on re-sync (CreatedOnce not honoured)"
ok "f: seal key unchanged after a re-sync (CreatedOnce)"

# the forward ends with its pod; end kubectl here too (Git Bash: the native kubectl.exe)
[ ! -r "/proc/$BAO_PF_PID/winpid" ] || taskkill //F //PID "$(cat "/proc/$BAO_PF_PID/winpid")" >/dev/null 2>&1 || true
kill "$BAO_PF_PID" 2>/dev/null || true; BAO_PF_PID=""
G delete pod gate-bao-0 >/dev/null
sleep 5
G wait --for=condition=Ready pod/gate-bao-0 --timeout=300s >/dev/null
bao_forward
for _ in $(seq 1 30); do unsealed 2>/dev/null && break; sleep 2; done
unsealed || fail "c: OpenBao sealed after a restart"
login_operator; pair
[ "$(prop_hash b)" = "$b0" ] || fail "c: data lost after the restart"
ok "c: restarted pod unsealed itself, data intact"
echo "GATE OK"
