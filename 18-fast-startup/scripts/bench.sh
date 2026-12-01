#!/usr/bin/env bash
# Benchmark of the start variants (images from scripts/build-images.sh), each with 2 CPUs and 512 MiB:
#   scripts/bench.sh [variant ...]      (default: jvm aot aot-spring native aot-trained, plus native at 128 MiB)
# Per variant: 5 cold starts on a fresh database (time from "docker run" to the first 200 of the readiness probe,
# Spring's "Started … in", RSS); then, on the last start, 60 s of load for the warm-up curve (requests per 5 s
# window) and 60 s measured (req/s, p99, RSS after load). A start killed by its memory limit is recorded as OOM.
# Results: target/bench/<time>/results.md (+ raw CSV). Numbers from a laptop: medians, never a single run.
set -Eeuo pipefail

cd "$(dirname "$0")/.."   # 18-fast-startup
source scripts/lib.sh
trap 'echo "FAIL  line $LINENO: $BASH_COMMAND" >&2' ERR
VARIANTS="${*:-jvm aot aot-spring native aot-trained native@128m}"
RUNS="${RUNS:-5}"
RUN_DIR="target/bench/$(date +%Y%m%d-%H%M%S)"
NAME=fs-bench
mkdir -p "$RUN_DIR"
echo "variant,run,ready_ms,started_ms,rss_start_mib,rss_load_mib,rps,p99_ms,oom" > "$RUN_DIR/raw.csv"
echo "variant,second_bucket,rps" > "$RUN_DIR/warmup.csv"
echo "variant,mib" > "$RUN_DIR/images.csv"
[ -f target/build-times.csv ] && cp target/build-times.csv "$RUN_DIR/"
cleanup() {
    dock rm -f "$NAME" > /dev/null 2>&1 || true
    compose down -v > /dev/null 2>&1 || true
}
trap cleanup EXIT

# memory usage of the container in MiB (docker stats: "123.4MiB / 512MiB")
rss() {
    dock stats --no-stream --format '{{.MemUsage}}' "$NAME" | tr -d '\r' | awk '{print $1}' | python3 -c '
import re,sys
v=sys.stdin.read().strip()
m=re.match(r"([\d.]+)\s*([KMG]i?B)",v)
f={"KiB":1/1024,"MiB":1,"GiB":1024,"KB":1/1024,"MB":1,"GB":1024}
print(round(float(m.group(1))*f[m.group(2)],1) if m else "")' | tr -d '\r'
}
# Spring's own "Started CatalogApplication in 2.345 seconds" in ms
started() { dock logs "$NAME" 2>&1 | grep -o 'Started CatalogApplication in [0-9.]*' | awk '{printf "%.0f", $4 * 1000}'; }
oom() { dock inspect -f '{{.State.OOMKilled}}' "$NAME" 2> /dev/null | tr -d '\r' | grep -q true && echo 1 || echo 0; }
# k6 with its per-request CSV and summary into the run directory
measure() {
    local label="$1" duration="$2"
    dock run --rm --network "$NETWORK" -v "$(host_path scripts):/scripts:ro" -v "$(host_path "$RUN_DIR"):/out" \
        -e BASE="http://$NAME:8080" -e DURATION="$duration" "$LOAD_IMAGE" run --quiet \
        --out "csv=/out/$label.k6.csv" --summary-export "/out/$label.summary.json" /scripts/load.js \
        > "$RUN_DIR/$label.k6.log" 2>&1
}

for spec in $VARIANTS; do
    variant="${spec%@*}"
    memory=512m
    [ "$spec" = "$variant" ] || memory="${spec#*@}"
    echo "==> $spec"
    dock image inspect -f '{{.Size}}' "hephaestus/fs-catalog:$variant" | tr -d '\r' \
        | awk -v s="$spec" '{printf "%s,%.0f\n", s, $1/1048576}' >> "$RUN_DIR/images.csv"
    for run in $(seq 1 "$RUNS"); do
        fresh_db
        dock rm -f "$NAME" > /dev/null 2>&1 || true
        start=$(now_ms)
        # shellcheck disable=SC2046
        MEMORY=$memory dock run -d --name "$NAME" $(MEMORY=$memory run_opts) -p 127.0.0.1:18080:8080 \
            "hephaestus/fs-catalog:$variant" > /dev/null
        ready=""
        for _ in $(seq 1 1200); do
            if [ "$(code http://localhost:18080/actuator/health/readiness)" = 200 ]; then
                ready=$(($(now_ms) - start))
                break
            fi
            dock inspect -f '{{.State.Running}}' "$NAME" | grep -q true || break
            sleep 0.05
        done
        if [ -z "$ready" ]; then
            echo "$spec,$run,,,,,,,$(oom)" >> "$RUN_DIR/raw.csv"
            dock logs "$NAME" > "$RUN_DIR/$spec-$run.log" 2>&1 || true
            echo "      run $run: not ready (OOMKilled=$(oom))"
            continue
        fi
        rss_start=$(rss)
        if [ "$run" -lt "$RUNS" ]; then
            echo "$spec,$run,$ready,$(started),$rss_start,,,,0" >> "$RUN_DIR/raw.csv"
            echo "      run $run: ready in $ready ms, $rss_start MiB"
            continue
        fi
        measure "$spec-warmup" 60s || true
        measure "$spec-load" 60s || true
        if [ "$(oom)" = 1 ] || ! dock inspect -f '{{.State.Running}}' "$NAME" | grep -q true; then
            echo "$spec,$run,$ready,$(started),$rss_start,,,,1" >> "$RUN_DIR/raw.csv"
            echo "      run $run: died under load (OOMKilled=$(oom))"
            continue
        fi
        python3 - "$RUN_DIR" "$spec" <<'PY' | tr -d '\r' >> "$RUN_DIR/warmup.csv"
import csv, sys
run, spec = sys.argv[1], sys.argv[2]
times = []
with open(f"{run}/{spec}-warmup.k6.csv", newline="") as f:
    for row in csv.DictReader(f):
        if row["metric_name"] == "http_reqs":
            times.append(int(float(row["timestamp"])))
if times:
    t0 = min(times)
    counts = {}
    for t in times:
        bucket = (t - t0) // 5 * 5
        counts[bucket] = counts.get(bucket, 0) + 1
    for bucket in sorted(counts):
        if bucket < 60:
            print(f"{spec},{bucket},{counts[bucket] // 5}")
PY
        load=$(python3 - "$RUN_DIR/$spec-load.summary.json" <<'PY' | tr -d '\r'
import json, sys
m = json.load(open(sys.argv[1]))["metrics"]
print(f'{m["http_reqs"]["rate"]:.0f},{m["http_req_duration"]["p(99)"]:.2f}')
PY
)
        echo "$spec,$run,$ready,$(started),$rss_start,$(rss),$load,0" >> "$RUN_DIR/raw.csv"
        echo "      run $run: ready in $ready ms; under load ${load%,*} req/s, p99 ${load#*,} ms"
    done
    dock rm -f "$NAME" > /dev/null 2>&1 || true
done
python3 scripts/bench_report.py "$RUN_DIR" | tr -d '\r'
echo "BENCH OK — $RUN_DIR/results.md"
