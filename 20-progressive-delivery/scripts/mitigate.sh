#!/usr/bin/env bash
# The mitigations of docs/runbooks/inventory-availability.md. Each stops the bleeding; none looks for the cause.
#   scripts/mitigate.sh release [revision]   back to the last release that passed its analysis (or to the revision named),
#                                            at once, without canary steps
#   scripts/mitigate.sh pod <name>...    delete the sick pods; the Rollout starts new ones
#   scripts/mitigate.sh database         wake the hibernated database up and wait for it
set -Eeuo pipefail
cd "$(dirname "$0")/.."   # 20-progressive-delivery
source scripts/lib.sh

case "${1:-}" in
    release)
        # Argo CD with selfHeal (profile full) would put the release of Git back within minutes
        if MSYS_NO_PATHCONV=1 kubectl -n argocd get application progressive-delivery >/dev/null 2>&1; then
            fail "Argo CD manages 20 here: revert the commit in Git instead (docs/runbooks/inventory-availability.md)"
        fi
        TMP=$(mktemp -d); trap 'rm -rf "$TMP"' EXIT
        k get replicaset -l app.kubernetes.io/name=inventory -o json > "$TMP/replicasets"
        k get analysisrun -o json > "$TMP/analysisruns"
        k get rollout inventory -o json > "$TMP/rollout"
        (cd "$TMP" && PYTHONUTF8=1 python3 -c 'import json
load = lambda name: json.load(open(name, encoding="utf-8"))
print(json.dumps({"replicasets": load("replicasets")["items"], "analysisruns": load("analysisruns")["items"], "rollout": load("rollout")}))') \
            | PYTHONUTF8=1 python3 scripts/rollback.py ${2:+"$2"} > "$TMP/choice"
        choice() { python3 -c 'import json, sys; v = json.load(sys.stdin)[sys.argv[1]]; print(v if isinstance(v, str) else json.dumps(v))' "$1" < "$TMP/choice" | tr -d '\r'; }
        k annotate replicaset "$(choice leave)" hephaestus.io/rolled-back=true --overwrite >/dev/null
        k patch rollout inventory --type=json -p "$(choice patch)" >/dev/null
        settle inventory
        ok "Inventory runs the earlier release again" ;;
    pod)
        shift
        [ "$#" -gt 0 ] || fail "which pod?"
        k delete pod "$@" --wait=false
        sleep 5
        k wait --for=condition=Ready pod -l app.kubernetes.io/name=inventory --timeout=180s >/dev/null 2>&1 || true
        ok "deleted $*" ;;
    database)
        k annotate cluster.postgresql.cnpg.io inventory-db cnpg.io/hibernation=off --overwrite >/dev/null
        # not --for=condition=Ready: a hibernated cluster calls itself healthy with no instance running
        k wait --for=jsonpath='{.status.readyInstances}'=1 cluster.postgresql.cnpg.io/inventory-db --timeout=300s >/dev/null
        ok "database inventory-db is up" ;;
    *)
        echo "usage: scripts/mitigate.sh release [revision] | pod <name>... | database" >&2
        exit 2 ;;
esac
