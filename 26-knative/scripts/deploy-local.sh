#!/usr/bin/env bash
# 26 on the local kind cluster (platform profile "knative"): builds the function with Jib, loads it into kind under
# dev.local (Knative does not resolve that registry to a digest), lets Argo CD sync knative-apps and waits for the
# Knative Services.
#   26-knative/scripts/deploy-local.sh        (~3-6 min; needs JDK 25, Docker, kind, kubectl)
set -euo pipefail
cd "$(dirname "$0")/../.."   # repository root
source 26-knative/scripts/lib.sh
./mvnw -q -N install -Dspotless.check.skip=true -Djacoco.skip=true
./mvnw -q -f 26-knative/pom.xml package jib:dockerBuild -DskipTests
docker tag hephaestus/knative-forge-inspector:jib dev.local/hephaestus/knative-forge-inspector:jib
kind load docker-image dev.local/hephaestus/knative-forge-inspector:jib --name "$CLUSTER"
# knative-apps is in sync wave 1: the root Application creates it only after the waves before are healthy
deadline=$(( $(now) + 600 ))
until MSYS_NO_PATHCONV=1 kubectl -n argocd get application knative-apps >/dev/null 2>&1; do
    [ "$(now)" -lt "$deadline" ] || fail "no Application knative-apps (root Application platform, profile knative?)"
    sleep 5
done
MSYS_NO_PATHCONV=1 kubectl -n argocd annotate application knative-apps argocd.argoproj.io/refresh=hard --overwrite >/dev/null
until k get "$KSVC" forge-inspector >/dev/null 2>&1; do
    [ "$(now)" -lt "$deadline" ] || fail "Argo CD did not create the Knative Services (Application knative-apps)"
    sleep 5
done
k wait --for=condition=Ready cluster.postgresql.cnpg.io/kn-db --timeout=600s >/dev/null || fail "database kn-db not Ready"
for s in catalog-jvm catalog-aot catalog-aot-spring catalog-native forge-inspector; do wait_ready "$s" 600; done
ok "Knative Services Ready: $(k get "$KSVC" -o name | tr '\n' ' ')"
