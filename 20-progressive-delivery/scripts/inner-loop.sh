#!/usr/bin/env bash
# One inner-loop round trip with Skaffold (profile dev), measured: a harmless change in Inventory's resources ->
# build -> kind load -> apply -> the Rollout replaces its pods (no canary steps) -> a pod of the new revision answers.
# The first "skaffold run" warms caches and is not measured. The marker file is removed on exit.
#   20-progressive-delivery/scripts/inner-loop.sh
# Needs skaffold, JDK 25, Docker, kind, kubectl; 20 deployed (scripts/deploy-local.sh). Afterwards Inventory runs the
# Skaffold image: scripts/deploy-local.sh puts back the :jib one.
set -euo pipefail
cd "$(dirname "$0")/.."   # 20-progressive-delivery
source scripts/lib.sh
command -v skaffold >/dev/null || fail "skaffold is not installed (https://skaffold.dev/docs/install/)"
MARK=../19-service-mesh/inventory/src/main/resources/inner-loop-marker.txt
trap 'rm -f "$MARK"' EXIT

echo "inner loop $(date +%s%N)" > "$MARK"
skaffold run -p dev --status-check=false > target/inner-loop-warmup.log 2>&1 || fail "warm-up run (target/inner-loop-warmup.log)"
settle inventory >/dev/null || fail "Inventory not Healthy after the warm-up"

before=$(rollout_field inventory currentPodHash)
t0=$(now)
echo "inner loop $(date +%s%N)" > "$MARK"
skaffold run -p dev --status-check=false > target/inner-loop.log 2>&1 || fail "skaffold run (target/inner-loop.log)"
t_deployed=$(now)
wait_phase inventory Healthy 300 || fail "Inventory not Healthy"
[ "$(rollout_field inventory currentPodHash)" != "$before" ] || fail "no new revision: was the change picked up?"
probe gateway
until [ "$(as gateway "curl -s -o /dev/null -w '%{http_code}' -H 'API-Version: 2' http://inventory/api/stock/ANVIL-01")" = 200 ]; do
    [ "$(( $(now) - t0 ))" -lt 600 ] || fail "no answer"; sleep 1
done
t_end=$(now)
ok "inner loop: $(( t_end - t0 )) s from the change to an answer (build + load + apply $(( t_deployed - t0 )) s, rollout $(( t_end - t_deployed )) s)"
