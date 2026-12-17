#!/usr/bin/env bash
# The 13 stack in Docker Compose, fresh and ready: images and the traffic jar (unless SKIP_BUILD=true), down -v (the
# local forge must not be decommissioned yet), up --wait, then wait for the monolith and forge-service. Used by
# scripts/e2e.sh and by the Gherkin e2e (28-bdd-e2e).
#   13-modular-monolith/scripts/stack-up.sh        (stop it: docker compose -p hephaestus-13 down -v)
# Needs JDK 25 and Docker.
set -euo pipefail

cd "$(dirname "$0")/.."   # 13-modular-monolith
PROJECT=hephaestus-13
RUN="target/e2e-$(date +%Y%m%d-%H%M%S)"
compose() { docker compose -f compose.yaml -p "$PROJECT" "$@"; }
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
fail() { echo "FAIL  $*" >&2; compose logs --tail=60 modular forge-service >&2 || true; exit 1; }
mkdir -p "$RUN"

if [ "${SKIP_BUILD:-false}" != "true" ]; then
    echo "==> build (images, traffic jar)"
    ../mvnw -B -ntp -f pom.xml package jib:dockerBuild -DskipTests -Dspotless.check.skip=true > "$RUN/build.log" 2>&1 \
        || { tail -40 "$RUN/build.log"; fail "build"; }
fi

echo "==> stack"
# A fresh stack: in kept databases the local forge is already decommissioned and "before" could not start
compose down -v > /dev/null 2>&1 || true
compose up -d --wait > "$RUN/compose.log" 2>&1 || { cat "$RUN/compose.log"; fail "compose up"; }
for url in http://localhost:18080/actuator/health/readiness http://localhost:18081/actuator/health/readiness; do
    for _ in $(seq 1 60); do [ "$(code "$url")" = "200" ] && break; sleep 2; done
    [ "$(code "$url")" = "200" ] || fail "$url not ready"
done
echo "ok    monolith, forge-service, supplier, Kafka, two databases up"
