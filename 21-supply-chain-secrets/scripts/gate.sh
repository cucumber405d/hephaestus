#!/usr/bin/env bash
# The two assumptions 21 stands on, checked on the cluster before any manifest (plan Task 2):
#   1 one image reference works for everyone: pushed from the host to localhost:5001, a pod pulls it as
#     kind-registry:5000/..., a pod resolves and reaches kind-registry:5000 (what Kyverno does), tools on network
#     kind read it there
#   2 cosign signs with the key in OpenBao Transit (hashivault://cosign-21) and verifies with that key and with the
#     exported public key (what Kyverno does)
# Needs platform/registry.sh, 21's ServiceAccounts (k8s/secrets/accounts.yaml) and scripts/openbao-pubkey.sh first.
#   21-supply-chain-secrets/scripts/gate.sh
set -euo pipefail
cd "$(dirname "$0")/.."   # 21-supply-chain-secrets
source scripts/lib.sh
GATE_NS=supply-gate
SOURCE_IMAGE="${GATE_SOURCE_IMAGE:-busybox:1.37.0}"

echo "==> 1. one image reference for host, nodes, pods, tools"
docker pull -q "$SOURCE_IMAGE" >/dev/null
docker tag "$SOURCE_IMAGE" "$REGISTRY_HOST/hephaestus/supply-gate:1"
docker push -q "$REGISTRY_HOST/hephaestus/supply-gate:1" >/dev/null
# Not docker inspect: with Docker Desktop's containerd store RepoDigests can name an index the push did not upload
digest=$(registry_digest hephaestus/supply-gate 1)
[ -n "$digest" ] || fail "no digest after the push"
ref="$REGISTRY_CLUSTER/hephaestus/supply-gate@$digest"
kubectl create namespace "$GATE_NS" --dry-run=client -o yaml | kubectl apply -f - >/dev/null
MSYS_NO_PATHCONV=1 kubectl -n "$GATE_NS" delete pod pull probe --ignore-not-found >/dev/null
MSYS_NO_PATHCONV=1 kubectl -n "$GATE_NS" run pull --image="$ref" --restart=Never --command -- sh -c 'echo pulled' >/dev/null
MSYS_NO_PATHCONV=1 kubectl -n "$GATE_NS" wait --for=jsonpath='{.status.phase}'=Succeeded pod/pull --timeout=120s >/dev/null \
    || fail "a node did not pull $ref"
ok "a node pulled $ref"
code=$(MSYS_NO_PATHCONV=1 kubectl -n "$GATE_NS" run probe -i --rm --restart=Never --image="$CURL_IMAGE" --quiet -- \
    curl -s -o /dev/null -w '%{http_code}' "http://$REGISTRY_CLUSTER/v2/" 2>/dev/null | tr -d '\r' || true)
[ "$code" = 200 ] || fail "a pod reaches http://$REGISTRY_CLUSTER/v2/: got '$code'"
ok "a pod resolves and reaches $REGISTRY_CLUSTER (as Kyverno will)"
code=$(tool "$CURL_IMAGE" -s -o /dev/null -w '%{http_code}' \
    -H 'Accept: application/vnd.oci.image.index.v1+json, application/vnd.oci.image.manifest.v1+json, application/vnd.docker.distribution.manifest.list.v2+json, application/vnd.docker.distribution.manifest.v2+json' \
    "http://$REGISTRY_CLUSTER/v2/hephaestus/supply-gate/manifests/$digest" 2>"$PRIV/tool.err" | tr -d '\r' || true)
[ "$code" = 200 ] || { cat "$PRIV/tool.err" >&2; fail "a tool container on network kind reads the manifest: HTTP '$code'"; }
ok "tool containers read $REGISTRY_CLUSTER"

echo "==> 2. cosign with the key in OpenBao Transit"
cosign_token
bao_forward
cosign sign --yes --key hashivault://cosign-21 --tlog-upload=false --allow-http-registry --allow-insecure-registry "$ref" >/dev/null 2>"$PRIV/sign.err" \
    || { cat "$PRIV/sign.err" >&2; fail "cosign sign --key hashivault://cosign-21"; }
ok "signed $ref with hashivault://cosign-21"
cosign verify --key hashivault://cosign-21 --insecure-ignore-tlog --allow-http-registry --allow-insecure-registry "$ref" >/dev/null 2>"$PRIV/v1.err" \
    || { cat "$PRIV/v1.err" >&2; fail "cosign verify with the Transit key"; }
cosign verify --key /w/target/cosign-21.pub --insecure-ignore-tlog --allow-http-registry --allow-insecure-registry "$ref" >/dev/null 2>"$PRIV/v2.err" \
    || { cat "$PRIV/v2.err" >&2; fail "cosign verify with the exported public key"; }
ok "verified with the Transit key and with target/cosign-21.pub"
MSYS_NO_PATHCONV=1 kubectl delete namespace "$GATE_NS" --wait=false >/dev/null
echo "GATE OK"
