#!/usr/bin/env bash
# Benchmark of the start variants (images from scripts/build-images.sh), each with 2 CPUs and 512 MiB:
#   scripts/bench.sh [variant ...]      (default: jvm aot aot-spring native aot-trained, plus native at 128 MiB)
# Per variant: 5 cold starts on a fresh database (time from "docker run" to the first 200 of the readiness probe,
# Spring's "Started … in", RSS); then, on the last start, 60 s of load for the warm-up curve (requests per 5 s
# window) and 60 s measured (req/s, p99, RSS after load). A start killed by its memory limit is recorded as OOM.
# Results: target/bench/<time>/results.md (+ raw CSV). Start columns are medians of the cold starts; the load
# columns come from one run per variant (n=1) — compare variants within one bench run.
set -Eeuo pipefail

cd "$(dirname "$0")/.."   # 18-fast-startup
source scripts/lib.sh
trap 'echo "FAIL  line $LINENO: $BASH_COMMAND" >&2' ERR
VARIANTS="${*:-jvm aot aot-spring native aot-trained native@128m}"
RUNS="${RUNS:-5}"
RUN_DIR="target/bench/$(date +%Y%m%d-%H%M%S)"
NAME=fs-bench
mkdir -p "$RUN_DIR"
echo "variant,run,ready_ms,started_ms,rss_start_mib,rss_load_mib,rps,p99_ms,failed_pct,status" > "$RUN_DIR/raw.csv"
echo "variant,second_bucket,rps" > "$RUN_DIR/warmup.csv"
echo "variant,mib" > "$RUN_DIR/images.csv"
[ -f target/build-times.csv ] && cp target/build-times.csv "$RUN_DIR/"
cleanup() {
    dock rm -f "$NAME" > /dev/null 2>&1 || true
    compose down -v > /dev/null 2>&1 || true
}
trap cleanup EXIT

rss() { rss_mib "$NAME"; }
# Spring's own "Started CatalogApplication in 2.345 seconds" in ms
started() { dock logs "$NAME" 2>&1 | grep -o 'Started CatalogApplication in [0-9.]*' | awk '{printf "%.0f", $4 * 1000}'; }
# why a container is not (or no longer) serving: oom | exit:<code> | timeout
failure() {
    local state
    state=$(dock inspect -f '{{.State.Running}} {{.State.OOMKilled}} {{.State.ExitCode}}' "$NAME" 2> /dev/null | tr -d '\r')
    case "$state" in
        "true "*) echo timeout ;;
        *" true "*) echo oom ;;
        *) echo "exit:${state##* }" ;;
    esac
}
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
    if ! dock image inspect "hephaestus/fs-catalog:$variant" > /dev/null 2>&1; then
        echo "      skipped: no image hephaestus/fs-catalog:$variant (scripts/build-images.sh $variant)"
        continue
    fi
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
            why=$(failure)
            echo "$spec,$run,,,,,,,,$why" >> "$RUN_DIR/raw.csv"
            dock logs "$NAME" > "$RUN_DIR/$spec-$run.log" 2>&1 || true
            echo "      run $run: not ready ($why)"
            continue
        fi
        rss_start=$(rss)
        if [ "$run" -lt "$RUNS" ]; then
            echo "$spec,$run,$ready,$(started),$rss_start,,,,,ok" >> "$RUN_DIR/raw.csv"
            echo "      run $run: ready in $ready ms, $rss_start MiB"
            continue
        fi
        measure "$spec-warmup" 60s || true
        measure "$spec-load" 60s || true
        if ! dock inspect -f '{{.State.Running}}' "$NAME" | tr -d '\r' | grep -q true; then
            why=$(failure)
            echo "$spec,$run,$ready,$(started),$rss_start,,,,,$why" >> "$RUN_DIR/raw.csv"
            echo "      run $run: died under load ($why)"
            continue
        fi
        if [ ! -s "$RUN_DIR/$spec-load.summary.json" ] || [ ! -s "$RUN_DIR/$spec-warmup.k6.csv" ]; then
            echo "$spec,$run,$ready,$(started),$rss_start,,,,,load-failed" >> "$RUN_DIR/raw.csv"
            echo "      run $run: the load did not run (see $RUN_DIR/$spec-*.k6.log)"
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
# failed: requests k6 counts as failed, or failed checks (a wrong 2xx/3xx), whichever is higher
failed = max(m["http_req_failed"]["value"], 1 - m["checks"]["value"]) * 100
print(f'{m["http_reqs"]["rate"]:.0f},{m["http_req_duration"]["p(99)"]:.2f},{failed:.2f}')
PY
)
        echo "$spec,$run,$ready,$(started),$rss_start,$(rss),$load,ok" >> "$RUN_DIR/raw.csv"
        echo "      run $run: ready in $ready ms; under load (req/s, p99 ms, failed %): $load"
    done
    dock rm -f "$NAME" > /dev/null 2>&1 || true
done
python3 scripts/bench_report.py "$RUN_DIR" | tr -d '\r'
echo "BENCH OK — $RUN_DIR/results.md"
