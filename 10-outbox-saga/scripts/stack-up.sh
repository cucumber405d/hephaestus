#!/usr/bin/env bash
# The 10 stack in Docker Compose, fresh and ready: images (unless SKIP_BUILD=true), down -v, up with a 60 s saga step
# timeout, then wait until all four services are ready. Used by scripts/e2e.sh and by the Gherkin e2e (28-bdd-e2e).
#   10-outbox-saga/scripts/stack-up.sh        (stop it: docker compose -p hephaestus-10 down -v)
# Needs JDK 25 and Docker.
set -euo pipefail

cd "$(dirname "$0")/.."   # 10-outbox-saga
PROJECT=hephaestus-10
compose() { docker compose -p "$PROJECT" "$@"; }
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }

if [ "${SKIP_BUILD:-false}" != "true" ]; then
    echo "==> images"
    ../mvnw -B -ntp -f pom.xml package jib:dockerBuild -DskipTests -Dspotless.check.skip=true
fi

echo "==> stack"
compose down -v >/dev/null 2>&1 || true
# 60 s step timeout: the Kafka restart, with the outbox resubmission, takes longer than 30 s
export SAGA_STEP_TIMEOUT=60s
compose up -d
for url in http://localhost:8080 http://localhost:8081 http://localhost:8082 http://localhost:8083; do
    for _ in $(seq 1 90); do
        [ "$(code "$url/actuator/health/readiness")" = "200" ] && break
        sleep 2
    done
    if [ "$(code "$url/actuator/health/readiness")" != "200" ]; then
        echo "FAIL  $url not ready" >&2
        compose logs --tail=40 >&2 || true
        exit 1
    fi
done
echo "ok    stack ready (Kafka UI: http://localhost:8085)"
