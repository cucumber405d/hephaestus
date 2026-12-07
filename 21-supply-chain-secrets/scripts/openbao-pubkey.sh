#!/usr/bin/env bash
# The public key of OpenBao's Transit key cosign-21 (made by OpenBao's self-initialization) into
# target/cosign-21.pub and ConfigMap kyverno/cosign-21-pub - what Kyverno's policy for the local registry's images
# (k8s/policy/signed-images-key.yaml) verifies with. Reads it with the scripts' role openbao-operator-21; prints no
# secret.
#   21-supply-chain-secrets/scripts/openbao-pubkey.sh
set -euo pipefail
cd "$(dirname "$0")/.."   # 21-supply-chain-secrets
source scripts/lib.sh
bao_operator
bao_api GET transit/keys/cosign-21 | json 'd["data"]["keys"][str(d["data"]["latest_version"])]["public_key"]' \
    > "$PRIV/cosign.pub"
grep -q 'BEGIN PUBLIC KEY' "$PRIV/cosign.pub" || fail "public key of cosign-21"
# A ConfigMap, not a Secret: a public key, and Kyverno's CEL policies read it with resource.Get
MSYS_NO_PATHCONV=1 kubectl -n kyverno create configmap cosign-21-pub --from-file=cosign.pub="$PRIV/cosign.pub" \
    --dry-run=client -o yaml | kubectl apply -f - >/dev/null
mkdir -p target && cp "$PRIV/cosign.pub" target/cosign-21.pub
ok "public key of cosign-21 in ConfigMap kyverno/cosign-21-pub and target/cosign-21.pub"
