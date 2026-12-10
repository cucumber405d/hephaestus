#!/usr/bin/env bash
# One recorded run of a catalog image under load, shared by gc.sh and jfr.sh (sourced, not run).
#   recorded <label> <image> <memory> <JAVA_TOOL_OPTIONS | "native"> <out dir>
# Starts the image with a JFR recording (dump on exit), waits until ready, 30 s of warm-up load, 60 s measured load
# (k6 summary), RSS, a graceful stop (the recording is written), copies it out and prints its events as JSON
# (jfr of the JDK image, stack depth 1). Writes <out>/<label>.{summary.json,jfr,events.json,log} and prints
# "rps,p99_ms,failed_pct,memory_mib" on stdout ("died (OOMKilled true),,," when the container did not survive).
# settings=default, not profile: the recording is written to disk in the container as it runs, and that page cache
# counts against the container's memory. With "profile" a Serial run (thousands of GC events) reached 538 MiB
# container memory while NMT saw 339 MiB — without swap such a run is OOM-killed (scripts/memory-probe.sh).
JFR_OPTS="-XX:StartFlightRecording=filename=/tmp/rec.jfr,settings=default,dumponexit=true"

recorded() {
    local label="$1" image="$2" memory="$3" opts="$4" out="$5" name=fs-recorded args=() env=()
    if [ "$opts" = native ]; then
        args=("$JFR_OPTS")
    else
        env=(-e "JAVA_TOOL_OPTIONS=$opts $JFR_OPTS")
    fi
    fresh_db
    dock rm -f "$name" > /dev/null 2>&1 || true
    # shellcheck disable=SC2046
    dock run -d --name "$name" $(MEMORY=$memory run_opts) "${env[@]}" "$image" "${args[@]}" > /dev/null
    for _ in $(seq 1 240); do
        dock run --rm --network "$NETWORK" curlimages/curl -sf "http://$name:8080/actuator/health/readiness" \
            > /dev/null 2>&1 && break
        dock inspect -f '{{.State.Running}}' "$name" | grep -q true || break
        sleep 0.5
    done
    # A wait that runs out must fail, not go on as if ready (global review, item 19)
    dock run --rm --network "$NETWORK" curlimages/curl -sf "http://$name:8080/actuator/health/readiness" \
        > /dev/null 2>&1 || { echo "FAIL $label: $name not ready (stopped or 120 s)" >&2; exit 1; }
    dock run --rm --network "$NETWORK" -v "$(host_path scripts):/scripts:ro" -e BASE="http://$name:8080" \
        -e DURATION=30s "$LOAD_IMAGE" run --quiet /scripts/load.js > "$out/$label.warmup.log" 2>&1 || true
    dock run --rm --network "$NETWORK" -v "$(host_path scripts):/scripts:ro" -v "$(host_path "$out"):/out" \
        -e BASE="http://$name:8080" -e DURATION=60s "$LOAD_IMAGE" run --quiet \
        --summary-export "/out/$label.summary.json" /scripts/load.js > "$out/$label.load.log" 2>&1 || true
    local rss died=0
    rss=$(rss_mib "$name")
    # killed during the load (memory limit): the row says so instead of showing numbers of a dead process
    if ! dock inspect -f '{{.State.Running}}' "$name" | tr -d '\r' | grep -q true; then
        died="died (OOMKilled $(dock inspect -f '{{.State.OOMKilled}}' "$name" | tr -d '\r'))"
        rss=""
    fi
    dock stop -t 60 "$name" > /dev/null
    dock logs "$name" > "$out/$label.log" 2>&1 || true
    dock cp "$name:/tmp/rec.jfr" "$out/$label.jfr" > /dev/null 2>&1 || true
    dock rm -f "$name" > /dev/null
    compose down -v > /dev/null 2>&1 || true
    if [ -s "$out/$label.jfr" ]; then
        dock run --rm -v "$(host_path "$out"):/data" eclipse-temurin:25-jdk jfr print --json --stack-depth 1 \
            --events jdk.GarbageCollection,jdk.ExecutionSample,jdk.ObjectAllocationSample "/data/$label.jfr" \
            > "$out/$label.events.json"
    fi
    local load=",,"
    [ -s "$out/$label.summary.json" ] && load=$(python3 - "$out/$label.summary.json" <<'PY' | tr -d '\r'
import json, sys
m = json.load(open(sys.argv[1]))["metrics"]
failed = max(m["http_req_failed"]["value"], 1 - m["checks"]["value"]) * 100
print("%.0f,%.2f,%.2f" % (m["http_reqs"]["rate"], m["http_req_duration"]["p(99)"], failed))
PY
)
    [ "$died" = 0 ] || load="$died,,"
    echo "$load,$rss"
}
