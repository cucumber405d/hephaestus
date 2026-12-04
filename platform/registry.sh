#!/usr/bin/env bash
# A local OCI registry beside the kind cluster (21): signatures and attestations live in a registry, so images that
# Kyverno verifies cannot come from "kind load". Idempotent.
#   - container kind-registry (registry:2) on Docker network "kind": nodes and pods reach it as kind-registry:5000
#   - published on the host as localhost:5001: Jib, cosign and trivy push and read there (same repositories)
#   - containerd on every node: kind-registry:5000 over plain HTTP (hosts.toml)
#   - ConfigMap kube-public/local-registry-hosting (KEP-1755), so tools can discover it
#   platform/registry.sh            (after platform/bootstrap.sh; KIND_CLUSTER defaults to hephaestus)
set -euo pipefail
CLUSTER="${KIND_CLUSTER:-hephaestus}"
NAME=kind-registry
IMAGE="${REGISTRY_IMAGE:-registry:2.8.3}"

if [ "$(docker inspect -f '{{.State.Running}}' "$NAME" 2>/dev/null || true)" != true ]; then
    docker rm -f "$NAME" >/dev/null 2>&1 || true
    docker run -d --restart=always -p 127.0.0.1:5001:5000 --name "$NAME" "$IMAGE" >/dev/null
fi
if [ "$(docker inspect -f '{{json .NetworkSettings.Networks.kind}}' "$NAME")" = null ]; then
    docker network connect kind "$NAME"
fi

for node in $(kind get nodes --name "$CLUSTER"); do
    MSYS_NO_PATHCONV=1 docker exec "$node" mkdir -p /etc/containerd/certs.d/kind-registry:5000
    printf '[host."http://kind-registry:5000"]\n' \
        | MSYS_NO_PATHCONV=1 docker exec -i "$node" cp /dev/stdin /etc/containerd/certs.d/kind-registry:5000/hosts.toml
done

kubectl apply -f - >/dev/null <<YAML
apiVersion: v1
kind: ConfigMap
metadata:
  name: local-registry-hosting
  namespace: kube-public
data:
  localRegistryHosting.v1: |
    host: "localhost:5001"
    hostFromClusterNetwork: "kind-registry:5000"
    help: "https://kind.sigs.k8s.io/docs/user/local-registry/"
YAML
echo "registry: localhost:5001 (host) = kind-registry:5000 (nodes, pods)"
