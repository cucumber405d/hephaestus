#!/usr/bin/env bash
# Where does the memory of a JVM variant go under load? Runs an image with Native Memory Tracking at a generous limit
# (nothing gets killed), samples the container memory every 5 s during 40 s of load, then stops it gracefully: the
# JVM prints its NMT summary on exit (heap, class metadata, threads, code cache, GC structures, JFR, ...).
#   scripts/memory-probe.sh <label> <image> "<JAVA_TOOL_OPTIONS>" [limit, default 2g]
# Output: target/memory/<time>-<label>/{samples.txt,nmt.txt}.
set -Eeuo pipefail

cd "$(dirname "$0")/.."   # 18-fast-startup
source scripts/lib.sh
trap 'echo "FAIL  line $LINENO: $BASH_COMMAND" >&2' ERR
LABEL="${1:?label}" IMAGE="${2:?image}" OPTS="${3:-}" LIMIT="${4:-2g}"
OUT="target/memory/$(date +%Y%m%d-%H%M%S)-$LABEL"
NAME=fs-probe
mkdir -p "$OUT"
fresh_db
dock rm -f "$NAME" > /dev/null 2>&1 || true
# shellcheck disable=SC2046
dock run -d --name "$NAME" $(MEMORY=$LIMIT run_opts) -e JAVA_TOOL_OPTIONS="$OPTS -XX:NativeMemoryTracking=summary \
-XX:+UnlockDiagnosticVMOptions -XX:+PrintNMTStatistics" "$IMAGE" > /dev/null
for _ in $(seq 1 120); do
    dock run --rm --network "$NETWORK" curlimages/curl -sf "http://$NAME:8080/actuator/health/readiness" > /dev/null 2>&1 \
        && break
    sleep 1
done
# A wait that runs out must fail, not go on as if ready (global review, item 19)
dock run --rm --network "$NETWORK" curlimages/curl -sf "http://$NAME:8080/actuator/health/readiness" > /dev/null 2>&1 \
    || { echo "FAIL $NAME not ready after 120 s" >&2; exit 1; }
echo "ready: $(rss_mib "$NAME") MiB" | tee "$OUT/samples.txt"
dock run --rm --network "$NETWORK" -v "$(host_path scripts):/scripts:ro" -e BASE="http://$NAME:8080" -e DURATION=40s \
    "$LOAD_IMAGE" run --quiet /scripts/load.js > "$OUT/load.log" 2>&1 &
load=$!
for t in 5 10 15 20 25 30 35 40; do
    sleep 5
    echo "${t}s: $(rss_mib "$NAME") MiB" | tee -a "$OUT/samples.txt"
done
wait "$load" || true
dock stop -t 60 "$NAME" > /dev/null
dock logs "$NAME" 2>&1 | sed -n '/Native Memory Tracking/,$p' | tr -d '\r' > "$OUT/nmt.txt"
dock rm -f "$NAME" > /dev/null
compose down -v > /dev/null 2>&1 || true
grep -E "^Total|^-\s+[A-Z]" "$OUT/nmt.txt" | sed 's/(reserved=[0-9]*KB, //' | head -25
echo "PROBE OK — $OUT"
