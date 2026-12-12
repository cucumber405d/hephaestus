#!/usr/bin/env bash
# Quick check of the copy of 08 in Docker Compose: every mechanism answers live, an unknown offer is 404 everywhere.
#   24-chaos-engineering/scripts/compose-smoke.sh        (SKIP_BUILD=true to reuse images, KEEP_STACK=true to keep it up)
# Needs JDK 25 and Docker.
set -euo pipefail
cd "$(dirname "$0")/.."   # 24-chaos-engineering
PROJECT=hephaestus-24
BASE="http://localhost:${INVENTORY_PORT:-24080}"
MECHANISMS="r4j sccb spring"

ok() { echo "ok    $*"; }
fail() {
    echo "FAIL  $*" >&2
    docker compose -p "$PROJECT" logs --tail=60 >&2 || true
    exit 1
}
compose() { docker compose -p "$PROJECT" "$@"; }
code() { curl -s -o /dev/null -w '%{http_code}' "$@" || true; }
cleanup() { [ "${KEEP_STACK:-false}" = "true" ] || compose down -v >/dev/null 2>&1 || true; }

if [ "${SKIP_BUILD:-false}" != "true" ]; then
    echo "==> images"
    ../mvnw -B -ntp -f pom.xml package jib:dockerBuild -DskipTests -Dspotless.check.skip=true
fi

echo "==> stack"
compose down -v >/dev/null 2>&1 || true
trap cleanup EXIT
compose up -d
for _ in $(seq 1 90); do
    [ "$(code "$BASE/actuator/health/readiness")" = 200 ] && break
    sleep 2
done
[ "$(code "$BASE/actuator/health/readiness")" = 200 ] || fail "inventory did not become ready"
ok "stack ready: inventory -> supplier, redis, postgres"

for m in $MECHANISMS; do
    body=$(curl -s "$BASE/api/supply/$m/ANVIL-01")
    echo "$body" | grep -q '"source":"live"' || fail "$m healthy: $body"
    [ "$(code "$BASE/api/supply/$m/NOPE-01")" = 404 ] || fail "$m: unknown offer must be 404"
done
ok "all three mechanisms live, unknown offer 404"
echo "SMOKE OK"
