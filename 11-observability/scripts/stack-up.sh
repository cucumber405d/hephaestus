#!/usr/bin/env bash
# The 11 stack in Docker Compose, fresh and ready: images (unless SKIP_BUILD=true), down -v, up with a 60 s saga step
# timeout, then wait for the four services and Grafana. Used by scripts/e2e.sh and by the Gherkin e2e (28-bdd-e2e).
#   11-observability/scripts/stack-up.sh        (stop it: docker compose -p hephaestus-11 down -v)
# Needs JDK 25 and Docker.
set -euo pipefail

cd "$(dirname "$0")/.."   # 11-observability
PROJECT=hephaestus-11
GRAFANA="http://127.0.0.1:3000"
compose() { docker compose -p "$PROJECT" "$@"; }
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
fail() { echo "FAIL  $*" >&2; compose logs --tail=40 >&2 || true; exit 1; }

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
    [ "$(code "$url/actuator/health/readiness")" = "200" ] || fail "$url not ready"
done
for _ in $(seq 1 60); do
    [ "$(code "$GRAFANA/api/health")" = "200" ] && break
    sleep 2
done
[ "$(code "$GRAFANA/api/health")" = "200" ] || fail "Grafana not ready"
echo "ok    stack ready (Kafka UI: http://localhost:8085, Grafana: $GRAFANA)"
