#!/usr/bin/env bash
# 17 on the local kind cluster with images built here (before CI has published them to GHCR):
# jib:dockerBuild -> kind load -> databases (CNPG) -> Temporal from its Helm chart -> services and routes,
# all in hephaestus-17. Needs the platform with CNPG and the Gateway: platform/bootstrap.sh (any profile).
#   17-workflow-orchestration/scripts/deploy-local.sh      (SKIP_BUILD=true reuses the images)
# Needs helm and kind besides kubectl.
set -euo pipefail

cd "$(dirname "$0")/.."   # 17-workflow-orchestration
NAMESPACE=hephaestus-17
CLUSTER="${KIND_CLUSTER:-hephaestus}"
CHART_VERSION=1.8.0   # = versions.temporalChart in platform/apps/values.yaml

if [ "${SKIP_BUILD:-false}" != "true" ]; then
    echo "==> images"
    ../mvnw -B -ntp -f pom.xml package jib:dockerBuild -DskipTests -Dspotless.check.skip=true -q
fi
for image in ordering payment inventory delivery; do
    kind load docker-image "hephaestus/wf-$image:jib" --name "$CLUSTER"
done

echo "==> databases, services, routes"
kubectl get namespace "$NAMESPACE" > /dev/null 2>&1 || kubectl create namespace "$NAMESPACE"
kubectl apply -k k8s/overlays/local
kubectl -n "$NAMESPACE" wait --for=condition=Ready cluster/wf-db cluster/temporal-db --timeout=300s

echo "==> Temporal (chart $CHART_VERSION; its schema job runs first)"
# helm resolves the chart's optional dependencies against every local repository index: refresh them (a stale or
# missing index fails the install with "no cached repo found")
helm repo add temporal https://go.temporal.io/helm-charts --force-update > /dev/null
helm repo update > /dev/null
helm upgrade --install temporal temporal/temporal --version "$CHART_VERSION" \
    -n "$NAMESPACE" -f k8s/temporal/values.yaml --wait --timeout 15m

echo "==> services"
kubectl -n "$NAMESPACE" rollout restart deploy/ordering deploy/payment deploy/inventory deploy/delivery > /dev/null
kubectl -n "$NAMESPACE" rollout status deploy/ordering deploy/payment deploy/inventory deploy/delivery --timeout=300s
echo "ok    17 deployed: http://wf.localtest.me, Temporal UI http://temporal.localtest.me"
