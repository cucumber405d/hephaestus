#!/usr/bin/env bash
# The drills rely on it: while Argo CD is paused a change in the cluster stays (longer than its 60 s reconciliation),
# and resuming brings back the state in Git with a full sync - including the migration hook, which self-healing skips.
#   29-backup-dr/scripts/test/argocd-pause.sh      (about 3 minutes; needs platform/bootstrap.sh backup)
set -euo pipefail
cd "$(dirname "$0")/../.."   # 29-backup-dr
source scripts/lib.sh

replicas() { k get deployment catalog -o jsonpath='{.spec.replicas}'; }
migration() { k get job catalog-migrate -o jsonpath='{.metadata.uid}' 2>/dev/null || true; }

[ "$(replicas)" = 1 ] || { echo "ERROR the catalog does not have 1 replica: drills.sh reset first" >&2; exit 2; }
job=$(migration)
trap 'if argocd_paused; then resume_argocd; fi' EXIT
pause_argocd
k scale deployment catalog --replicas=2 >/dev/null
started=$(now)
while [ $(($(now) - started)) -lt 100 ]; do
    [ "$(replicas)" = 2 ] || fail "Argo CD undid the change $(($(now) - started)) s after the pause"
    sleep 4
done
ok "paused: the change is still there after 100 s"
resume_argocd
[ "$(replicas)" = 1 ] || fail "resumed, but the change is still there"
if argocd_paused; then fail "resumed, but automated sync is off"; fi
[ "$(migration)" != "$job" ] || fail "the full sync did not run the migration hook"
ok "resumed: state of Git, the migration ran again"
echo "ARGOCD PAUSE OK"
