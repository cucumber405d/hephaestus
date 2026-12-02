#!/usr/bin/env bash
# 18 on the local kind cluster with the images of scripts/build-images.sh: kind load -> CNPG database -> the four
# variants and the route in hephaestus-18. Needs the platform with CNPG and the Gateway: platform/bootstrap.sh.
#   18-fast-startup/scripts/deploy-local.sh
set -euo pipefail

cd "$(dirname "$0")/.."   # 18-fast-startup
NAMESPACE=hephaestus-18
CLUSTER="${KIND_CLUSTER:-hephaestus}"

for variant in jvm aot aot-spring native; do
    kind load docker-image "hephaestus/fs-catalog:$variant" --name "$CLUSTER"
done
kubectl get namespace "$NAMESPACE" > /dev/null 2>&1 || kubectl create namespace "$NAMESPACE"
kubectl apply -k k8s/overlays/local
kubectl -n "$NAMESPACE" wait --for=condition=Ready cluster/fs-db --timeout=300s
kubectl -n "$NAMESPACE" rollout restart deploy/catalog-jvm deploy/catalog-aot deploy/catalog-aot-spring \
    deploy/catalog-native > /dev/null
kubectl -n "$NAMESPACE" rollout status deploy/catalog-jvm deploy/catalog-aot deploy/catalog-aot-spring \
    deploy/catalog-native --timeout=300s
# the gateway learns the new endpoints a few seconds after the rollout: up to 60 s per variant
for variant in jvm aot aot-spring native; do
    for _ in $(seq 1 60); do
        status=$(curl -s -o /dev/null -w '%{http_code}' -H 'Host: fs.localtest.me' "http://127.0.0.1/$variant/api/categories")
        [ "$status" = 200 ] && break
        sleep 1
    done
    [ "$status" = 200 ] || { echo "FAIL  $variant through the gateway: $status" >&2; exit 1; }
done
echo "ok    18 deployed: http://fs.localtest.me/{jvm,aot,aot-spring,native}/api/items"
