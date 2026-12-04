#!/usr/bin/env bash
# Brings OpenBao (platform component "openbao") to the state 21 needs; idempotent - run it after every cluster or
# laptop restart (OpenBao starts sealed):
#   init (1 key share; unseal key + root token -> Secret openbao/openbao-init, a learning shortcut) -> unseal ->
#   KV v2 at secret/ -> Transit + key cosign-21 (ecdsa-p256) -> Kubernetes auth: role openbao-reader-21
#   (ServiceAccount openbao-reader in hephaestus-21, policy external-secrets-21: read the OAuth2 client secrets) and
#   role openbao-reader-21-keycloak (in keycloak, policy external-secrets-21-keycloak: also the users' passwords) -> policy cosign-21 (sign, verify, read cosign-21) -> OAuth2 client secrets of
#   21 and the passwords of its realm's test users seeded with random values unless present -> public key -> ConfigMap kyverno/cosign-21-pub (cosign.pub).
# Prints no secret value.
#   21-supply-chain-secrets/scripts/openbao-init.sh
set -euo pipefail
cd "$(dirname "$0")/.."   # 21-supply-chain-secrets
source scripts/lib.sh

MSYS_NO_PATHCONV=1 kubectl -n "$BAO_NS" wait --for=jsonpath='{.status.phase}'=Running "pod/$BAO_POD" --timeout=300s >/dev/null
bao_forward

status() { bao_api GET sys/seal-status none | json "d[\"$1\"]"; }
if [ "$(status initialized)" != True ]; then
    echo '{"secret_shares":1,"secret_threshold":1}' | bao_api PUT sys/init none > "$PRIV/init.json" || fail "init"
    json 'd["root_token"]' < "$PRIV/init.json" > "$PRIV/root-token"
    json 'd["keys_base64"][0]' < "$PRIV/init.json" > "$PRIV/unseal-key"
    # Until the Secret exists this is the only copy of the keys: kept in a file for the user only, beside the
    # script's output, and removed once the Secret is there
    mkdir -p target; (umask 077; cp "$PRIV/init.json" target/openbao-init.json)
    rm -f "$PRIV/init.json"
    MSYS_NO_PATHCONV=1 kubectl -n "$BAO_NS" create secret generic openbao-init \
        --from-file=root-token="$PRIV/root-token" --from-file=unseal-key="$PRIV/unseal-key" >/dev/null \
        || fail "Secret $BAO_NS/openbao-init not created. OpenBao is initialized: its only keys are in
      $(pwd)/target/openbao-init.json (root_token, keys_base64). Create the Secret from them by hand
      (root-token, unseal-key), then delete that file"
    rm -f target/openbao-init.json
    ok "initialized (unseal key and root token in Secret $BAO_NS/openbao-init)"
fi
bao_load_init 2>/dev/null || fail "Secret $BAO_NS/openbao-init missing or empty, but OpenBao is initialized: its keys are lost.
      Start OpenBao over (its data is lost): kubectl -n $BAO_NS delete pvc data-$BAO_POD --wait=false; kubectl -n $BAO_NS delete pod $BAO_POD
      then run this script again."
if [ "$(status sealed)" = True ]; then
    python3 -c 'import json, sys; print(json.dumps({"key": open(sys.argv[1]).read().strip()}))' "$PRIV/unseal-key" \
        | bao_api PUT sys/unseal none > /dev/null || fail "unseal"
    ok "unsealed"
fi
for _ in $(seq 1 30); do
    bao_api GET sys/health none > /dev/null 2>&1 && break   # 200 once the Raft leader is active
    sleep 2
done

mounts=$(bao_api GET sys/mounts | json '" ".join(d["data"].keys())')
case " $mounts " in *" secret/ "*) ;; *) echo '{"type":"kv","options":{"version":"2"}}' | bao_api POST sys/mounts/secret >/dev/null || fail "kv" ;; esac
case " $mounts " in *" transit/ "*) ;; *) echo '{"type":"transit"}' | bao_api POST sys/mounts/transit >/dev/null || fail "transit" ;; esac
bao_api GET transit/keys/cosign-21 >/dev/null 2>&1 \
    || echo '{"type":"ecdsa-p256"}' | bao_api POST transit/keys/cosign-21 >/dev/null || fail "transit key"

auths=$(bao_api GET sys/auth | json '" ".join(d["data"].keys())')
case " $auths " in *" kubernetes/ "*) ;; *) echo '{"type":"kubernetes"}' | bao_api POST sys/auth/kubernetes >/dev/null || fail "k8s auth" ;; esac
# OpenBao runs in the cluster: its own ServiceAccount reviews tokens (chart: authDelegator)
echo '{"kubernetes_host":"https://kubernetes.default.svc:443"}' | bao_api POST auth/kubernetes/config >/dev/null \
    || fail "k8s auth config"

# The app's namespace reads the OAuth2 client secrets; Keycloak's (the realm import) also the test users' passwords
python3 -c 'import json; print(json.dumps({"policy": "path \"secret/data/hephaestus-21/oauth2\" { capabilities = [\"read\"] }\n"}))' \
    | bao_api PUT sys/policies/acl/external-secrets-21 >/dev/null || fail "policy external-secrets-21"
python3 -c 'import json; print(json.dumps({"policy": "".join(f"path \"secret/data/hephaestus-21/{p}\" {{ capabilities = [\"read\"] }}\n" for p in ("oauth2", "users"))}))' \
    | bao_api PUT sys/policies/acl/external-secrets-21-keycloak >/dev/null || fail "policy external-secrets-21-keycloak"
python3 -c 'import json; print(json.dumps({"policy": "\n".join([
    "path \"transit/keys/cosign-21\" { capabilities = [\"read\"] }",
    "path \"transit/sign/cosign-21\" { capabilities = [\"update\"] }",
    "path \"transit/sign/cosign-21/*\" { capabilities = [\"update\"] }",
    "path \"transit/verify/cosign-21\" { capabilities = [\"update\"] }",
    "path \"transit/verify/cosign-21/*\" { capabilities = [\"update\"] }"]) + "\n"}))' \
    | bao_api PUT sys/policies/acl/cosign-21 >/dev/null || fail "policy cosign-21"
echo '{"bound_service_account_names":["openbao-reader"],"bound_service_account_namespaces":["hephaestus-21"],"policies":["external-secrets-21"],"ttl":"1h"}' \
    | bao_api POST auth/kubernetes/role/openbao-reader-21 >/dev/null || fail "role openbao-reader-21"
echo '{"bound_service_account_names":["openbao-reader"],"bound_service_account_namespaces":["keycloak"],"policies":["external-secrets-21-keycloak"],"ttl":"1h"}' \
    | bao_api POST auth/kubernetes/role/openbao-reader-21-keycloak >/dev/null || fail "role openbao-reader-21-keycloak"

if ! bao_api GET secret/data/hephaestus-21/oauth2 >/dev/null 2>&1; then
    python3 -c 'import json, secrets; print(json.dumps({"data": {k: secrets.token_urlsafe(24) for k in ("ordering", "shop-gateway", "inventory")}}))' \
        | bao_api POST secret/data/hephaestus-21/oauth2 >/dev/null || fail "seed OAuth2 client secrets"
    ok "OAuth2 client secrets of 21 created in OpenBao (random)"
fi
if ! bao_api GET secret/data/hephaestus-21/users >/dev/null 2>&1; then
    python3 -c 'import json, secrets; print(json.dumps({"data": {u: secrets.token_urlsafe(18) for u in ("alice", "bob", "admin")}}))' \
        | bao_api POST secret/data/hephaestus-21/users >/dev/null || fail "seed user passwords"
    ok "passwords of the realm's test users created in OpenBao (random)"
fi

bao_api GET transit/keys/cosign-21 | json 'd["data"]["keys"][str(d["data"]["latest_version"])]["public_key"]' \
    > "$PRIV/cosign.pub"
grep -q 'BEGIN PUBLIC KEY' "$PRIV/cosign.pub" || fail "public key of cosign-21"
# A ConfigMap, not a Secret: a public key, and Kyverno's CEL policies read it with resource.Get
MSYS_NO_PATHCONV=1 kubectl -n kyverno create configmap cosign-21-pub --from-file=cosign.pub="$PRIV/cosign.pub" \
    --dry-run=client -o yaml | kubectl apply -f - >/dev/null
mkdir -p target && cp "$PRIV/cosign.pub" target/cosign-21.pub
ok "OpenBao ready: KV secret/, Transit key cosign-21, Kubernetes auth roles openbao-reader-21(-keycloak); public key in ConfigMap kyverno/cosign-21-pub and target/cosign-21.pub"
