#!/usr/bin/env bash
# 23 on the local kind cluster: jib -> kind load -> Argo CD (profile "flags") deploys k8s/overlays/local -> databases,
# migrations, services ready -> the ingress answers. The pods are replaced so freshly loaded images under the same tag
# are used (deleting pods changes no manifest, so Argo CD's selfHeal has nothing to revert).
# Needs the platform: platform/bootstrap.sh flags <branch>.
#   23-feature-flags/scripts/deploy-local.sh        (SKIP_BUILD=true to reuse the images)
# Needs JDK 25, Docker, kind, kubectl.
set -euo pipefail
cd "$(dirname "$0")/.."   # 23-feature-flags
source scripts/lib.sh
CLUSTER="${KIND_CLUSTER:-hephaestus}"

kubectl -n argocd get application feature-flags >/dev/null 2>&1 \
    || fail "no Argo CD Application feature-flags: run platform/bootstrap.sh flags <branch> first"

if [ "${SKIP_BUILD:-false}" != "true" ]; then
    ../mvnw -B -ntp -q -f pom.xml package jib:dockerBuild -DskipTests -Dspotless.check.skip=true
fi
for service in gateway ordering inventory; do
    kind load docker-image "hephaestus/flags-$service:jib" --name "$CLUSTER"
done

# Argo CD creates the namespace and the resources in waves; wait for them to exist before waiting on them
deadline=$(( $(now) + 600 ))
until k get cluster/ordering-db cluster/inventory-db deploy/flagd deploy/gateway >/dev/null 2>&1; do
    [ "$(now)" -lt "$deadline" ] || fail "Argo CD did not create the 23 resources in 10 min"
    sleep 5
done
k wait --for=condition=Ready cluster/ordering-db cluster/inventory-db --timeout=600s
k wait --for=condition=Complete job/ordering-migrate job/inventory-migrate --timeout=600s
k delete pod -l 'app.kubernetes.io/name in (gateway,ordering,inventory)' --wait=false >/dev/null
k rollout status deploy/flagd deploy/inventory deploy/ordering deploy/gateway --timeout=300s

for _ in $(seq 1 60); do
    [ "$(code -H 'API-Version: 2' "$INGRESS/api/stock/ANVIL-01")" = 200 ] && break
    sleep 2
done
[ "$(code -H 'API-Version: 2' "$INGRESS/api/stock/ANVIL-01")" = 200 ] || fail "23 through the ingress"
ok "23 deployed: http://$HOST/api/stock/ANVIL-01"
