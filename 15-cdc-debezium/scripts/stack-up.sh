#!/usr/bin/env bash
# The 15 stack in Docker Compose, fresh and ready: images (unless SKIP_BUILD=true), down -v, up --wait with the outbox
# mode and a short outbox retention, ordering and forge-service ready, then the Debezium connector registered. Used by
# scripts/e2e.sh and by the Gherkin e2e (28-bdd-e2e).
#   15-cdc-debezium/scripts/stack-up.sh        (stop it: docker compose -p hephaestus-15 down -v)
# OUTBOX_MODE=debezium (default) | modulith. Needs JDK 25 and Docker.
set -euo pipefail

cd "$(dirname "$0")/.."   # 15-cdc-debezium
PROJECT=hephaestus-15
export OUTBOX_MODE="${OUTBOX_MODE:-debezium}"
# Short retention: the cleanup's deletes must happen during the run (they must not reach the topic)
export OUTBOX_RETENTION="${OUTBOX_RETENTION:-5s}" OUTBOX_CLEANUP_INTERVAL="${OUTBOX_CLEANUP_INTERVAL:-5s}"
RUN="target/e2e-$(date +%Y%m%d-%H%M%S)"
compose() { MSYS_NO_PATHCONV=1 docker compose -f compose.yaml -p "$PROJECT" "$@"; }
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
fail() { echo "FAIL  $*" >&2; compose logs --tail=60 ordering forge-service connect >&2 || true; exit 1; }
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
echo "ok    ordering, forge-service, supplier, Kafka, Apicurio, Kafka Connect, two databases up (mode $OUTBOX_MODE)"

echo "==> connector"
# From the host, after Ordering is ready (its Flyway migration creates the outbox and the publication)
scripts/register-connector.sh http://localhost:18083 connect/ordering-outbox.json \
    http://localhost:18080/actuator/health/readiness > "$RUN/connector.log" 2>&1 \
    || { cat "$RUN/connector.log"; fail "connector"; }
echo "ok    Debezium connector ordering-outbox RUNNING (registered in both modes)"
