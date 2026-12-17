#!/usr/bin/env bash
# The 16 stack in Docker Compose, fresh and ready: images (unless SKIP_BUILD=true), down -v, up --wait, then wait for
# ordering and forge-service. Used by scripts/e2e.sh and by the Gherkin e2e (28-bdd-e2e).
#   16-cqrs-event-sourcing/scripts/stack-up.sh        (stop it: docker compose -p hephaestus-16 down -v)
# Needs JDK 25 and Docker.
set -euo pipefail

cd "$(dirname "$0")/.."   # 16-cqrs-event-sourcing
PROJECT=hephaestus-16
RUN="target/e2e-$(date +%Y%m%d-%H%M%S)"
compose() { MSYS_NO_PATHCONV=1 docker compose -f compose.yaml -p "$PROJECT" "$@"; }
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
fail() { echo "FAIL  $*" >&2; compose logs --tail=60 ordering forge-service schema-init >&2 || true; exit 1; }
mkdir -p "$RUN"

if [ "${SKIP_BUILD:-false}" != "true" ]; then
    echo "==> build (images)"
    ../mvnw -B -ntp -f pom.xml package jib:dockerBuild -DskipTests -Dspotless.check.skip=true > "$RUN/build.log" 2>&1 \
        || { tail -40 "$RUN/build.log"; fail "build"; }
fi

echo "==> stack"
compose down -v > /dev/null 2>&1 || true
compose up -d --wait > "$RUN/compose.log" 2>&1 || { cat "$RUN/compose.log"; fail "compose up"; }
for url in http://localhost:18080/actuator/health/readiness http://localhost:18081/actuator/health/readiness; do
    for _ in $(seq 1 60); do [ "$(code "$url")" = "200" ] && break; sleep 2; done
    [ "$(code "$url")" = "200" ] || fail "$url not ready"
done
echo "ok    ordering, forge-service, supplier, Kafka, Apicurio, two databases up"
