#!/usr/bin/env bash
# The 06 stack in Docker Compose, fresh and ready behind the gateway: images (unless SKIP_BUILD=true), down -v, up,
# then wait until stock and availability answer. Used by scripts/e2e.sh and by the Gherkin e2e (28-bdd-e2e).
#   06-service-communication/scripts/stack-up.sh        (stop it: docker compose -p hephaestus-06 down -v)
# Needs JDK 25 and Docker.
set -euo pipefail

cd "$(dirname "$0")/.."   # 06-service-communication
PROJECT=hephaestus-06
BASE="http://localhost:${GATEWAY_PORT:-8080}"
compose() { docker compose -p "$PROJECT" "$@"; }
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }

if [ "${SKIP_BUILD:-false}" != "true" ]; then
    echo "==> images"
    ../mvnw -B -ntp -f pom.xml package jib:dockerBuild -DskipTests -Dspotless.check.skip=true
fi

echo "==> stack"
compose down -v >/dev/null 2>&1 || true
compose up -d
for _ in $(seq 1 90); do
    if [ "$(code -H 'API-Version: 2' "$BASE/api/stock/ANVIL-01")" = "200" ] \
        && [ "$(code "$BASE/api/orders/availability/ANVIL-01")" = "200" ]; then
        break
    fi
    sleep 2
done
if [ "$(code "$BASE/api/orders/availability/ANVIL-01")" != "200" ]; then
    echo "FAIL  stack did not become ready" >&2
    compose logs --tail=60 >&2 || true
    exit 1
fi
echo "ok    stack ready behind the gateway"
