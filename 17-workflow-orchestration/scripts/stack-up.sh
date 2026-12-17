#!/usr/bin/env bash
# The 17 stack in Docker Compose, fresh and ready: images (unless SKIP_BUILD=true), down -v, up with the receipt step
# on seconds, then wait for the four services. Used by scripts/e2e.sh and by the Gherkin e2e (28-bdd-e2e).
#   17-workflow-orchestration/scripts/stack-up.sh        (stop it: docker compose -p hephaestus-17 down -v)
# Needs JDK 25 and Docker.
set -euo pipefail

cd "$(dirname "$0")/.."   # 17-workflow-orchestration
PROJECT=hephaestus-17
RUN="target/e2e-$(date +%Y%m%d-%H%M%S)"
# The receipt step on seconds: reminder after 10 s, the v2 second reminder at 15 s, closed after 20 s
export ORDERS_RECEIPT_REMINDER_AFTER=10s ORDERS_RECEIPT_AUTO_CLOSE_AFTER=20s ORDERS_DIGEST_OLDER_THAN=1s
compose() { MSYS_NO_PATHCONV=1 docker compose -f compose.yaml -p "$PROJECT" "$@"; }
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
fail() { echo "FAIL  $*" >&2; compose logs --tail=60 ordering payment inventory delivery >&2 || true; exit 1; }
mkdir -p "$RUN"

if [ "${SKIP_BUILD:-false}" != "true" ]; then
    echo "==> build (images)"
    ../mvnw -B -ntp -f pom.xml package jib:dockerBuild -DskipTests -Dspotless.check.skip=true > "$RUN/build.log" 2>&1 \
        || { tail -40 "$RUN/build.log"; fail "build"; }
fi

echo "==> stack"
compose down -v > /dev/null 2>&1 || true
compose up -d > "$RUN/up.log" 2>&1 || { cat "$RUN/up.log"; fail "compose up"; }
for url in http://localhost:18080 http://localhost:18081 http://localhost:18082 http://localhost:18083; do
    for _ in $(seq 1 90); do
        [ "$(code "$url/actuator/health/readiness")" = "200" ] && break
        sleep 2
    done
    [ "$(code "$url/actuator/health/readiness")" = "200" ] || fail "$url not ready"
done
echo "ok    stack ready (Temporal UI http://localhost:18233)"
