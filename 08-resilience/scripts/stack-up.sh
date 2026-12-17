#!/usr/bin/env bash
# The 08 stack in Docker Compose, fresh and ready: images (unless SKIP_BUILD=true), down -v, up, then wait for
# inventory and the supplier. Used by scripts/e2e.sh and by the Gherkin e2e (28-bdd-e2e).
#   08-resilience/scripts/stack-up.sh        (stop it: docker compose -p hephaestus-08 down -v)
# Needs JDK 25 and Docker.
set -euo pipefail

cd "$(dirname "$0")/.."   # 08-resilience
PROJECT=hephaestus-08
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
    if [ "$(code http://localhost:8080/actuator/health/readiness)" = "200" ] \
        && [ "$(code http://localhost:8090/actuator/health)" = "200" ]; then
        break
    fi
    sleep 2
done
if [ "$(code http://localhost:8080/actuator/health/readiness)" != "200" ]; then
    echo "FAIL  inventory did not become ready" >&2
    compose logs --tail=60 >&2 || true
    exit 1
fi
echo "ok    stack ready: inventory -> toxiproxy -> supplier, redis"
