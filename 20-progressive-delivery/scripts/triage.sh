#!/usr/bin/env bash
# First look at a burning Inventory budget (docs/runbooks/inventory-availability.md): the database, the 5xx share of
# every pod over TRIAGE_WINDOW seconds (default 30), the age of the release. Changes nothing. The last line is the
# verdict: database, pod <names>, release, few, healthy or unknown.
set -Eeuo pipefail
cd "$(dirname "$0")/.."   # 20-progressive-delivery
source scripts/lib.sh
WINDOW="${TRIAGE_WINDOW:-30}"
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT

metrics() {   # metrics <before|after>: the Prometheus page of every pod
    local ip
    while read -r _ ip _; do
        [ -z "$ip" ] || as drill "curl -s --max-time 5 http://$ip:8081/actuator/prometheus" > "$TMP/$1-$ip" || true
    done < "$TMP/pods"
}

probe drill
k get pods -l app.kubernetes.io/name=inventory --field-selector=status.phase=Running \
    -o jsonpath='{range .items[*]}{.metadata.name} {.status.podIP} {.status.conditions[?(@.type=="Ready")].status} {.metadata.deletionTimestamp}{"\n"}{end}' \
    | tr -d '\r' | awk 'NF == 3' > "$TMP/pods"
metrics before
sleep "$WINDOW"
metrics after
k get cluster.postgresql.cnpg.io inventory-db -o jsonpath='{.status.readyInstances} {.spec.instances}' | tr -d '\r' > "$TMP/database"
k get replicaset -l "rollouts-pod-template-hash=$(rollout_field inventory currentPodHash),app.kubernetes.io/name=inventory" \
    -o jsonpath='{.items[0].metadata.creationTimestamp}' | tr -d '\r' > "$TMP/release"

PYTHONUTF8=1 python3 - "$TMP" <<'PY' | PYTHONUTF8=1 python3 scripts/triage.py
import datetime, json, pathlib, sys
tmp = pathlib.Path(sys.argv[1])
text = lambda name: (tmp / name).read_text(encoding="utf-8", errors="replace") if (tmp / name).exists() else ""
numbers = [int(n) for n in text("database").split()]
ready, wanted = numbers if len(numbers) == 2 else (0, numbers[0] if numbers else 1)   # no ready instance: field absent
born = datetime.datetime.fromisoformat(text("release").strip().replace("Z", "+00:00"))
age = int((datetime.datetime.now(datetime.timezone.utc) - born).total_seconds())
pods = []
for line in text("pods").splitlines():
    name, ip, is_ready = line.split()
    pods.append({"name": name, "ready": is_ready == "True", "before": text(f"before-{ip}"), "after": text(f"after-{ip}")})
print(json.dumps({"database": {"ready": ready, "wanted": wanted}, "release_age_s": age, "pods": pods}))
PY
