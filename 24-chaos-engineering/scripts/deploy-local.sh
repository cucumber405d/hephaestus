#!/usr/bin/env bash
# 24 on the local kind cluster: jib -> kind load -> Argo CD (profile "chaos") deploys k8s/overlays/local -> database,
# Redis, Supplier, Inventory ready -> the ingress answers. The pods are replaced so freshly loaded images under the same
# tag are used (deleting pods changes no manifest, so Argo CD's selfHeal has nothing to revert).
# Needs the platform: platform/bootstrap.sh chaos <branch>.
#   24-chaos-engineering/scripts/deploy-local.sh        (SKIP_BUILD=true to reuse the images)
# Needs JDK 25, Docker, kind, kubectl.
set -euo pipefail
cd "$(dirname "$0")/.."   # 24-chaos-engineering
source scripts/lib.sh
CLUSTER="${KIND_CLUSTER:-hephaestus}"

# Right after bootstrap.sh the root Application may not have created the child Applications yet
deadline=$(( $(now) + 600 ))
until kubectl -n argocd get application chaos-engineering >/dev/null 2>&1; do
    [ "$(now)" -lt "$deadline" ] \
        || fail "no Argo CD Application chaos-engineering after 10 min: run platform/bootstrap.sh chaos <branch> first"
    sleep 5
done

if [ "${SKIP_BUILD:-false}" != "true" ]; then
    ../mvnw -B -ntp -q -f pom.xml package jib:dockerBuild -DskipTests -Dspotless.check.skip=true
fi
for service in inventory supplier; do
    kind load docker-image "hephaestus/chaos-$service:jib" --name "$CLUSTER"
done

# Argo CD creates the resources in waves; wait for them to exist before waiting on them
deadline=$(( $(now) + 600 ))
until k get cluster/inventory-db deploy/redis deploy/supplier deploy/inventory >/dev/null 2>&1; do
    [ "$(now)" -lt "$deadline" ] || fail "Argo CD did not create the 24 resources in 10 min"
    sleep 5
done
k wait --for=condition=Ready cluster/inventory-db --timeout=600s
k delete pod -l 'app.kubernetes.io/name in (inventory,supplier)' --wait=false >/dev/null
k rollout status deploy/redis deploy/supplier deploy/inventory --timeout=300s

for _ in $(seq 1 60); do
    [ "$(code "$INGRESS/api/supply/r4j/ANVIL-01")" = 200 ] && break
    sleep 2
done
[ "$(code "$INGRESS/api/supply/r4j/ANVIL-01")" = 200 ] || fail "24 through the ingress"
ok "24 deployed: http://$HOST/api/supply/r4j/ANVIL-01"
