#!/usr/bin/env bash
# Bootstraps the shared platform:
#   1. kind cluster "hephaestus" (unless it exists; CI creates it with helm/kind-action),
#   2. Argo CD via Helm (the only imperative install),
#   3. the root Application "platform" (App-of-Apps) for a profile and a Git revision.
# From then on Argo CD pulls everything else from Git, including its own configuration.
#   platform/bootstrap.sh [minimal|full|scaling|mesh|delivery|supply-chain|flags|chaos|crossplane|knative|backstage|backup] [git-revision]      (defaults: minimal, main)
# The revision (branch, tag or commit SHA) must exist on GitHub: Argo CD reads the repository, not the working tree.
# Needs Docker, kind, kubectl, helm.
set -euo pipefail

PROFILE="${1:-minimal}"
REVISION="${2:-main}"
CLUSTER=hephaestus
REPO_URL=https://github.com/cucumber405d/hephaestus.git

cd "$(dirname "$0")"   # platform
if [ ! -f "apps/values-$PROFILE.yaml" ]; then
    echo "Unknown profile: $PROFILE (expected minimal, full, scaling, mesh, delivery, supply-chain, flags, chaos, crossplane, knative, backstage or backup)" >&2
    exit 2
fi
# Single source of truth for the Argo CD chart version: the App-of-Apps values (Argo CD manages itself with it)
ARGOCD_CHART_VERSION=$(sed -n 's/^argocdChartVersion: *//p' apps/values.yaml | tr -d '\r"')

if ! kind get clusters 2>/dev/null | grep -x "$CLUSTER" >/dev/null; then
    kind create cluster --config kind/cluster.yaml
fi
kubectl config use-context "kind-$CLUSTER"

# Helm only for the very first install: once the Application "argocd" exists, Argo CD owns the release and a
# second "helm upgrade" would fight it. The local values are used once; Argo CD then converges to the Git revision.
if kubectl -n argocd get application argocd >/dev/null 2>&1; then
    echo "==> Argo CD already manages itself, skipping Helm"
else
    echo "==> Argo CD $ARGOCD_CHART_VERSION"
    # One lost connection must not end the whole installation (it did in the CI of 23): five tries
    for attempt in 1 2 3 4 5; do
        helm repo add argo https://argoproj.github.io/argo-helm --force-update >/dev/null && break
        [ "$attempt" -lt 5 ] || { echo "FAIL  the Helm repository of Argo CD does not answer" >&2; exit 1; }
        sleep $((attempt * 5))
    done
    helm upgrade --install argocd argo/argo-cd --version "$ARGOCD_CHART_VERSION" \
        --namespace argocd --create-namespace -f argocd/values.yaml --wait --timeout 10m
fi

echo "==> root Application: profile $PROFILE, revision $REVISION"
kubectl apply -f - <<YAML
apiVersion: argoproj.io/v1alpha1
kind: Application
metadata:
  name: platform
  namespace: argocd
spec:
  project: default
  source:
    repoURL: $REPO_URL
    targetRevision: "$REVISION"
    path: platform/apps
    helm:
      valueFiles:
        - values-$PROFILE.yaml
      parameters:
        - name: targetRevision
          value: "$REVISION"
          forceString: true
  destination:
    server: https://kubernetes.default.svc
    namespace: argocd
  syncPolicy:
    automated:
      prune: true
      selfHeal: true
    # A child that never becomes healthy keeps a wave open; retries instead of a stuck operation
    retry:
      limit: 10
      backoff:
        duration: 10s
        factor: 2
        maxDuration: 3m
YAML

# smoke.sh checks the catalog and Grafana, which the light profiles do not have
case "$PROFILE" in
    minimal | full) NEXT="05-platform-gitops/scripts/smoke.sh $PROFILE" ;;
    *) NEXT="wait until every Application is Synced and Healthy, then docs/start.md of the profile's subproject" ;;
esac
cat <<INFO

Argo CD is syncing the platform. Watch:  kubectl -n argocd get applications -w
UI (once the gateway is up): http://argocd.localtest.me   user admin, password: see below (not printed: logs leak)
  kubectl -n argocd get secret argocd-initial-admin-secret -o jsonpath='{.data.password}' | base64 -d; echo
Then:                         $NEXT
INFO
