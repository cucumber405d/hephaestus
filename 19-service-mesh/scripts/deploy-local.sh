#!/usr/bin/env bash
# 19 on the local kind cluster with images built here: jib -> kind load -> namespace enrolled in ambient first (so
# every pod starts captured) -> mesh and services -> migrations -> rollout -> the route through the ingress.
# Needs the platform with gateway, cnpg and istio: platform/bootstrap.sh mesh (or full).
#   19-service-mesh/scripts/deploy-local.sh        (SKIP_BUILD=true to reuse the images)
# Needs JDK 25, Docker, kind, kubectl.
set -euo pipefail
cd "$(dirname "$0")/.."   # 19-service-mesh
source scripts/lib.sh
CLUSTER="${KIND_CLUSTER:-hephaestus}"

kubectl get gatewayclass istio-waypoint >/dev/null 2>&1 \
    || fail "Istio ambient is not installed (platform/bootstrap.sh mesh, component istio)"

if [ "${SKIP_BUILD:-false}" != "true" ]; then
    ../mvnw -B -ntp -q -f pom.xml package jib:dockerBuild -DskipTests -Dspotless.check.skip=true
fi
for service in gateway ordering inventory; do
    kind load docker-image "hephaestus/mesh-$service:jib" --name "$CLUSTER"
done

kubectl apply -f k8s/mesh/enrol.yaml
# Migration jobs are immutable once created: replace them
k delete job ordering-migrate inventory-migrate --ignore-not-found >/dev/null
kubectl apply -k k8s/overlays/local
k wait --for=condition=Ready cluster/ordering-db cluster/inventory-db --timeout=300s
k wait --for=condition=Complete job/ordering-migrate job/inventory-migrate --timeout=300s
k wait --for=condition=Programmed gateway/waypoint --timeout=180s
k rollout restart deploy/gateway deploy/ordering deploy/inventory-v1 deploy/inventory-v2 >/dev/null
k rollout status deploy/gateway deploy/ordering deploy/inventory-v1 deploy/inventory-v2 --timeout=300s
# rollout status returns once the new pods are ready; the old ones are still terminating (preStop 10 s, grace 45 s),
# and in that state istio-cni has already taken them out of ambient and ztunnel resets connections to them. The e2e
# checks every pod of 19, so wait until the old ones are gone.
for _ in $(seq 1 90); do
    terminating=$(k get pods -l 'app.kubernetes.io/name in (gateway,ordering,inventory)' \
        -o jsonpath='{range .items[*]}{.metadata.deletionTimestamp}{"\n"}{end}' | tr -d '\r' | grep -c . || true)
    [ "$terminating" -eq 0 ] && break
    sleep 2
done
scripts/route.sh 100 0 plain >/dev/null

for _ in $(seq 1 60); do
    [ "$(code -H 'API-Version: 2' "$INGRESS/api/stock/ANVIL-01")" = 200 ] && break
    sleep 1
done
[ "$(code -H 'API-Version: 2' "$INGRESS/api/stock/ANVIL-01")" = 200 ] || fail "19 through the ingress"
ok "19 deployed: http://mesh.localtest.me/api/stock/ANVIL-01"
