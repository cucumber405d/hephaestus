#!/usr/bin/env bash
# The 07 stack in Docker Compose, fresh and ready: images (unless SKIP_BUILD=true), down -v, up, then wait for the
# gateway and - inside the Compose network, they publish no ports - Ordering and Inventory. Used by scripts/e2e.sh and
# by the Gherkin e2e (28-bdd-e2e).
#   07-security/scripts/stack-up.sh        (stop it: docker compose -p hephaestus-07 down -v)
# Needs JDK 25 and Docker.
set -euo pipefail

cd "$(dirname "$0")/.."   # 07-security
PROJECT=hephaestus-07
BASE="http://localhost:8080"
BASE_2="http://localhost:${GATEWAY_2_PORT:-8081}"   # the second gateway replica
CURL_IMAGE=curlimages/curl:8.11.1
compose() { docker compose -p "$PROJECT" "$@"; }
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
incluster() { docker run --rm --network "${PROJECT}_default" "$CURL_IMAGE" -s "$@"; }

if [ "${SKIP_BUILD:-false}" != "true" ]; then
    echo "==> images"
    ../mvnw -B -ntp -f pom.xml package jib:dockerBuild -DskipTests -Dspotless.check.skip=true
fi

echo "==> stack"
compose down -v >/dev/null 2>&1 || true
compose up -d
docker pull -q "$CURL_IMAGE" >/dev/null
ready() {
    [ "$(code "$BASE/actuator/health/readiness")" = "200" ] \
        && [ "$(code "$BASE_2/actuator/health/readiness")" = "200" ] \
        && [ "$(incluster -o /dev/null -w '%{http_code}' http://ordering:8080/actuator/health/readiness)" = "200" ] \
        && [ "$(incluster -o /dev/null -w '%{http_code}' http://inventory:8080/actuator/health/readiness)" = "200" ]
}
for _ in $(seq 1 90); do
    if ready; then break; fi
    sleep 2
done
if ! ready; then
    echo "FAIL  stack did not become ready" >&2
    compose logs --tail=60 >&2 || true
    exit 1
fi
echo "ok    stack ready (Keycloak healthy, services ready)"
