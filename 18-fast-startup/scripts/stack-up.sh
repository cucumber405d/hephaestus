#!/usr/bin/env bash
# One start variant of the 18 catalog, fresh and ready: a new database, the variant's container on port 18080 (images
# from scripts/build-images.sh). Used by the Gherkin e2e (28-bdd-e2e), once per variant.
#   18-fast-startup/scripts/stack-up.sh <jvm|aot|aot-spring|native>   (stop it: scripts/stack-up.sh --down)
# Needs Docker and curl.
set -euo pipefail
cd "$(dirname "$0")/.."   # 18-fast-startup
source scripts/lib.sh
NAME=fs-e2e
if [ "${1:-}" = "--down" ]; then
    dock rm -f "$NAME" > /dev/null 2>&1 || true
    compose down -v > /dev/null 2>&1 || true
    exit 0
fi
variant="${1:?usage: stack-up.sh <jvm|aot|aot-spring|native> | --down}"
fresh_db
dock rm -f "$NAME" > /dev/null 2>&1 || true
# shellcheck disable=SC2046
dock run -d --name "$NAME" $(run_opts) -p 127.0.0.1:18080:8080 "hephaestus/fs-catalog:$variant" > /dev/null
for _ in $(seq 1 120); do
    [ "$(code http://localhost:18080/actuator/health/readiness)" = 200 ] && break
    dock inspect -f '{{.State.Running}}' "$NAME" | grep -q true || { dock logs "$NAME" 2>&1 | tail -40 >&2; echo "FAIL  $variant exited" >&2; exit 1; }
    sleep 0.5
done
[ "$(code http://localhost:18080/actuator/health/readiness)" = 200 ] || { echo "FAIL  $variant not ready" >&2; exit 1; }
echo "ok    $variant ready"
