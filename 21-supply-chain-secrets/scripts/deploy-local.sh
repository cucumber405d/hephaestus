#!/usr/bin/env bash
# 21 on the local kind cluster: registry -> OpenBao (unsealed and configured by itself) -> 21's identities and the
# cosign public key -> the three images through the supply
# chain (Jib, SBOM, Trivy, attest, sign) -> overlay by digest -> manifests (Kyverno admits only what passes) ->
# secrets from OpenBao -> realm import -> migrations -> services -> HTTP through the platform Gateway, HTTPS through
# 21's Gateway with the CA of cert-manager.
# Needs the platform with gateway, cnpg, keycloak, certManager, externalSecrets, openbao, kyverno:
# platform/bootstrap.sh supply-chain (or full).
#   21-supply-chain-secrets/scripts/deploy-local.sh        (SKIP_BUILD=true reuses target/supply/images.txt if still current)
set -euo pipefail
cd "$(dirname "$0")/.."   # 21-supply-chain-secrets
source scripts/lib.sh

for crd in imagevalidatingpolicies.policies.kyverno.io externalsecrets.external-secrets.io certificates.cert-manager.io \
        keycloakrealmimports.k8s.keycloak.org clusters.postgresql.cnpg.io; do
    kubectl get crd "$crd" >/dev/null 2>&1 || fail "CRD $crd missing: platform/bootstrap.sh supply-chain"
done
../platform/registry.sh
# OpenBao configures and unseals itself (platform component openbao: static seal, self-initialization)
for _ in $(seq 1 60); do MSYS_NO_PATHCONV=1 kubectl -n "$BAO_NS" get "pod/$BAO_POD" >/dev/null 2>&1 && break; sleep 5; done
MSYS_NO_PATHCONV=1 kubectl -n "$BAO_NS" wait --for=condition=Ready "pod/$BAO_POD" --timeout=300s >/dev/null \
    || fail "pod $BAO_NS/$BAO_POD not Ready (platform component openbao: kubectl -n argocd get application openbao)"
bao_wait_unsealed 180   # Ready also while it still initialises itself
ok "OpenBao initialized and unsealed by itself"
# 21's identities first: the scripts sign (cosign-signer) and read the public key (openbao-operator) before the rest
MSYS_NO_PATHCONV=1 kubectl apply -f k8s/app/namespace.yaml >/dev/null
k apply -f k8s/secrets/accounts.yaml >/dev/null
scripts/openbao-pubkey.sh
if [ "${SKIP_BUILD:-false}" = true ] && ! images_current; then
    echo "      SKIP_BUILD: target/supply/images.txt is from another cosign-21 key or the registry lost an image - building"
fi
if [ "${SKIP_BUILD:-false}" != true ] || ! images_current; then
    [ -s base-image.txt ] || scripts/supply.sh --pin-base
    for m in inventory ordering gateway; do scripts/supply.sh "$m"; done
fi
scripts/overlay.sh >/dev/null

# Migration jobs are immutable once created: replace them
k delete job ordering-migrate inventory-migrate --ignore-not-found >/dev/null 2>&1 || true
kubectl kustomize target/overlay-local > target/rendered.yaml
kubectl apply -f target/rendered.yaml >/dev/null
ok "manifests applied (admitted by Kyverno)"
k wait --for=condition=Ready pushsecret --all --timeout=180s >/dev/null || fail "PushSecrets of 21 not Ready (seeding into OpenBao)"
ok "initial secrets of 21 in OpenBao (PushSecret, only where absent)"
# Sync now, not after External Secrets' error backoff (minutes): a store that changed its OpenBao role (or a value
# rotated in OpenBao) would otherwise wait out the retries of the old one
for es in keycloak/realm-21-secrets "$NS/oauth2-clients"; do
    MSYS_NO_PATHCONV=1 kubectl -n "${es%/*}" annotate externalsecret "${es#*/}" force-sync="$(date +%s)" --overwrite >/dev/null
done

MSYS_NO_PATHCONV=1 kubectl -n keycloak wait --for=condition=Ready externalsecret/realm-21-secrets --timeout=120s >/dev/null
k wait --for=condition=Ready externalsecret/oauth2-clients --timeout=120s >/dev/null
ok "secrets from OpenBao (ExternalSecrets Ready)"
k wait --for=condition=Ready certificate/secure-shop-21 --timeout=180s >/dev/null
MSYS_NO_PATHCONV=1 kubectl -n cert-manager get secret hephaestus-21-root-ca -o jsonpath='{.data.ca\.crt}' \
    | base64 -d > target/hephaestus-21-ca.crt
k create configmap hephaestus-21-ca --from-file=ca.crt="$(cd target && { pwd -W 2>/dev/null || pwd; })/hephaestus-21-ca.crt" \
    --dry-run=client -o yaml | kubectl apply -f - >/dev/null
ok "certificate Ready; CA in target/hephaestus-21-ca.crt and ConfigMap hephaestus-21-ca"
for _ in $(seq 1 90); do
    [ "$(MSYS_NO_PATHCONV=1 kubectl -n keycloak get keycloakrealmimport hephaestus-21 -o jsonpath='{.status.conditions[?(@.type=="Done")].status}' 2>/dev/null)" = True ] && break
    sleep 2
done
[ "$(MSYS_NO_PATHCONV=1 kubectl -n keycloak get keycloakrealmimport hephaestus-21 -o jsonpath='{.status.conditions[?(@.type=="Done")].status}')" = True ] \
    || fail "realm hephaestus-21 not imported"
ok "realm hephaestus-21 imported (placeholders from OpenBao)"
k wait --for=condition=Ready cluster/ordering-db cluster/inventory-db --timeout=300s >/dev/null
k wait --for=condition=Complete job/ordering-migrate job/inventory-migrate --timeout=300s >/dev/null
k rollout restart deploy/gateway deploy/ordering deploy/inventory >/dev/null
k rollout status deploy/gateway deploy/ordering deploy/inventory --timeout=300s
k wait --for=condition=Programmed gateway/supply-21 --timeout=180s >/dev/null

for _ in $(seq 1 60); do
    [ "$(curl -s -o /dev/null -w '%{http_code}' -H "Host: $HOST" "$INGRESS/actuator/health/readiness" || true)" = 200 ] && break
    sleep 2
done
[ "$(curl -s -o /dev/null -w '%{http_code}' -H "Host: $HOST" "$INGRESS/actuator/health/readiness" || true)" = 200 ] \
    || fail "21 through the ingress"
ok "21 deployed: http://$HOST (https with target/hephaestus-21-ca.crt)"
