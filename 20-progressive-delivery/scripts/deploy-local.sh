#!/usr/bin/env bash
# 20 on the local kind cluster with 19's images built here: jib (in 19-service-mesh) -> kind load -> namespace enrolled
# in ambient first -> mesh, services, Rollouts, observability -> migrations -> both Rollouts Healthy -> the ingress.
# Needs the platform with gateway, cnpg, istio, monitoring, argoRollouts: platform/bootstrap.sh delivery (or full).
#   20-progressive-delivery/scripts/deploy-local.sh        (SKIP_BUILD=true to reuse the images)
# A Rollout a drill or e2e left half way (aborted, paused) is promoted fully to what the manifests say.
# Needs JDK 25, Docker, kind, kubectl.
set -euo pipefail
cd "$(dirname "$0")/.."   # 20-progressive-delivery
source scripts/lib.sh
CLUSTER="${KIND_CLUSTER:-hephaestus}"

kubectl get gatewayclass istio-waypoint >/dev/null 2>&1 \
    || fail "Istio ambient is not installed (platform/bootstrap.sh delivery, component istio)"
kubectl get crd rollouts.argoproj.io >/dev/null 2>&1 || fail "Argo Rollouts is not installed (component argoRollouts)"
kubectl get crd prometheusrules.monitoring.coreos.com >/dev/null 2>&1 \
    || fail "Prometheus Operator is not installed (component monitoring)"
kubectl -n argo-rollouts rollout status deploy/argo-rollouts --timeout=300s >/dev/null

if [ "${SKIP_BUILD:-false}" != "true" ]; then
    ../mvnw -B -ntp -q -f ../19-service-mesh/pom.xml package jib:dockerBuild -DskipTests -Dspotless.check.skip=true
fi
for service in gateway ordering inventory; do
    kind load docker-image "hephaestus/mesh-$service:jib" --name "$CLUSTER"
done

kubectl apply -f k8s/mesh/enrol.yaml
# Migration jobs are immutable once created: replace them
k delete job ordering-migrate inventory-migrate --ignore-not-found >/dev/null
# The CNPG Clusters go through the operator's webhook: right after the platform comes up its pod may not serve yet
# ("connection refused" on apply). Wait for the operator and for a ready endpoint behind the webhook Service.
kubectl -n cnpg-system rollout status deploy/cnpg-cloudnative-pg --timeout=300s >/dev/null
deadline=$(( $(date +%s) + 120 ))
until kubectl -n cnpg-system get endpointslices -l kubernetes.io/service-name=cnpg-webhook-service \
        -o jsonpath='{.items[*].endpoints[?(@.conditions.ready==true)].addresses[0]}' 2>/dev/null | grep -q .; do
    [ "$(date +%s)" -lt "$deadline" ] || fail "the CNPG webhook has no ready endpoint"
    sleep 3
done
kubectl apply -k k8s/overlays/local
k wait --for=condition=Ready cluster/ordering-db cluster/inventory-db --timeout=300s
k wait --for=condition=Complete job/ordering-migrate job/inventory-migrate --timeout=300s
k wait --for=condition=Programmed gateway/waypoint --timeout=180s

# Freshly loaded images under the same tag: restart (restartAt replaces pods in place, no new revision)
restart_at=$(date -u +%Y-%m-%dT%H:%M:%SZ)
for r in inventory ordering; do
    k patch rollout "$r" --type=merge -p "{\"spec\":{\"restartAt\":\"$restart_at\"}}" >/dev/null
    settle "$r" || fail "Rollout $r is not Healthy"
done
k rollout restart deploy/gateway >/dev/null
k rollout status deploy/gateway deploy/alert-sink --timeout=300s
[ "$(route_weights)" = "inventory-stable=100 inventory-canary=0" ] || fail "route weights: $(route_weights)"

for _ in $(seq 1 60); do
    [ "$(code -H 'API-Version: 2' "$INGRESS/api/stock/ANVIL-01")" = 200 ] && break
    sleep 1
done
[ "$(code -H 'API-Version: 2' "$INGRESS/api/stock/ANVIL-01")" = 200 ] || fail "20 through the ingress"
ok "20 deployed: http://delivery.localtest.me/api/stock/ANVIL-01"
