#!/usr/bin/env bash
# Drill: the flagd provider in-process vs RPC, in Docker Compose. For each mode Ordering is recreated with
# FLAGS_PROVIDER, warmed up, then k6 orders at 20/s through the Gateway for 60 s with flagd up and 30 s with flagd
# stopped: latency p50/p99, unexpected answers, and which precheck variant the customers got (precheck at 50 %:
# in-process keeps the last flag set, RPC falls back to the default "off").
#   23-feature-flags/scripts/drill.sh        (SKIP_BUILD=true to reuse the images)
# Writes target/drills/<time>/results.md. Needs JDK 25, Docker, python3.
set -euo pipefail

cd "$(dirname "$0")/.."   # 23-feature-flags
PROJECT=hephaestus-23
BASE="http://localhost:${GATEWAY_PORT:-23080}"
LOAD_IMAGE="${LOAD_IMAGE:-grafana/k6:${K6_VERSION:-2.4.0}}"
OUT="target/drills/$(date +%Y-%m-%d_%H-%M-%S)"
mkdir -p "$OUT"

compose() { docker compose -p "$PROJECT" "$@"; }
code() { curl -s -o /dev/null -w '%{http_code}' "$@" || true; }
ready() {
    for _ in $(seq 1 90); do
        [ "$(code "$BASE/api/orders/availability/ANVIL-01")" = 200 ] && return 0
        sleep 2
    done
    echo "FAIL stack not ready" >&2
    exit 1
}
# k6 <log> <duration>: the load from a k6 container on the Compose network
k6() {
    MSYS_NO_PATHCONV=1 docker run --rm -i --network "${PROJECT}_default" -e BASE=http://gateway:8080 -e RATE=20 \
        -e "DURATION=$2" "$LOAD_IMAGE" run --quiet - < scripts/load.js > "$1" 2>&1 || true
}

if [ "${SKIP_BUILD:-false}" != "true" ]; then
    ../mvnw -B -ntp -q -f pom.xml package jib:dockerBuild -DskipTests -Dspotless.check.skip=true
fi

compose down -v >/dev/null 2>&1 || true
trap 'compose down -v >/dev/null 2>&1 || true' EXIT
compose up -d >/dev/null
ready
scripts/flags.sh set order-stock-precheck 50 >/dev/null

for mode in in-process rpc; do
    echo "==> $mode"
    FLAGS_PROVIDER=$mode compose up -d ordering >/dev/null
    ready
    sleep 5   # the provider connects to flagd
    k6 "$OUT/warmup-$mode.log" 20s
    k6 "$OUT/k6-$mode-up.log" 60s
    compose stop flagd >/dev/null
    k6 "$OUT/k6-$mode-down.log" 30s
    compose start flagd >/dev/null
    sleep 10   # back in sync before the next mode
done

python3 scripts/drill_report.py "$OUT" | tr -d '\r' > "$OUT/results.md"
cat "$OUT/results.md"
echo "DRILL OK: $OUT/results.md"
