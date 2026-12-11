#!/usr/bin/env bash
# One Chaos Mesh experiment of 24 against the 08 services: warm up, inject (chaos/<file>), check the hypothesis,
# remove the fault (also on FAIL or Ctrl+C), check recovery. Prints ok/FAIL lines, "<ID> OK" and one
# "RESULT <ID> key=value ..." line for scripts/drills.sh.
#   24-chaos-engineering/scripts/chaos.sh E1|E2        (after scripts/deploy-local.sh)
# CHAOS_FAIL_ON_PURPOSE=1 fails right after the injection (tests that nothing is left behind).
# Needs kubectl.
set -euo pipefail
cd "$(dirname "$0")/.."   # 24-chaos-engineering
source scripts/lib.sh
ID="${1:-}"
trap remove_all EXIT

# series <mechanism> <n>: n requests for ANVIL-01; every answer must be 200 from the cache. Sets TIMES (ms, in order).
series() {
    local m=$1 n=$2 i
    TIMES=()
    for i in $(seq 1 "$n"); do
        ask "$m" ANVIL-01
        [ "$STATUS" = 200 ] && [ "$SOURCE" = cache ] || fail "$ID $m request $i: $STATUS $SOURCE (expected 200 from the cache)"
        TIMES+=("$MILLIS")
    done
}
median() { printf '%s\n' "$@" | sort -n | awk '{ a[NR] = $1 } END { print a[int((NR + 1) / 2)] }'; }
# first index (1-based) from which every time stays under the limit: when the breaker began answering at once
fast_from() {
    local limit=$1; shift
    local i=$# from=$(( $# + 1 )) t
    local times=("$@")
    while [ "$i" -ge 1 ]; do
        t=${times[$((i - 1))]}
        [ "$t" -lt "$limit" ] || break
        from=$i
        i=$(( i - 1 ))
    done
    echo "$from"
}
# recover: the fault is gone, every mechanism answers live again (breakers half-open after 10 s)
recover() {
    remove_all
    local started
    started=$(now)
    warm
    ok "$ID recovered: all live again after $(( $(now) - started ))s"
}

# The shared part of E1 and E2: 12 requests per mechanism with the Supplier unreachable
breakers() {
    local spring_min=$1 m
    series spring 12
    local spring_med spring_lo
    spring_med=$(median "${TIMES[@]}")
    spring_lo=$(printf '%s\n' "${TIMES[@]}" | sort -n | head -1)
    # The median, not every request: at packet level one attempt now and then fails fast (a late packet of an attempt
    # that already gave up resets the next connection), so a single request may be cheaper than three full attempts
    [ "$spring_med" -ge "$spring_min" ] \
        || fail "$ID spring: median ${spring_med} ms; requests should pay their retries (>= ${spring_min} ms): ${TIMES[*]} ms"
    ok "$ID spring: 12 x cache, requests wait for their retries (median ${spring_med} ms, fastest ${spring_lo} ms)"
    series r4j 12
    R4J_FROM=$(fast_from 300 "${TIMES[@]}")
    [ "$R4J_FROM" -le 12 ] || fail "$ID r4j: the breaker never answered at once (${TIMES[*]} ms)"
    ok "$ID r4j: 12 x cache, at once from request $R4J_FROM (breaker open)"
    series sccb 12
    SCCB_FROM=$(fast_from 300 "${TIMES[@]}")
    [ "$SCCB_FROM" -le 12 ] || fail "$ID sccb: the breaker never answered at once (${TIMES[*]} ms)"
    ok "$ID sccb: 12 x cache, at once from request $SCCB_FROM (breaker open)"
    SPRING_MED=$spring_med
    SPRING_LO=$spring_lo
}

e1() {
    warm
    apply_chaos chaos/e1-supplier-delay.yaml
    local last
    last=$(fetch http://supplier/actuator/health | tail -1)
    awk -v s="${last##* }" 'BEGIN { exit !(s >= 1.4) }' || fail "E1: the delay is not there (supplier health in ${last##* } s)"
    ok "E1 fault seen: the Supplier answers in ${last##* } s"
    breakers 1400
    recover
    echo "RESULT E1 spring_median_ms=$SPRING_MED spring_fastest_ms=$SPRING_LO r4j_fast_from=$R4J_FROM sccb_fast_from=$SCCB_FROM"
}

e2() {
    warm
    apply_chaos chaos/e2-supplier-down.yaml
    local deadline=$(( $(now) + 60 )) last
    while :; do
        last=$(fetch http://supplier/actuator/health | tail -1)
        [ "${last%% *}" != 200 ] && break
        [ "$(now)" -lt "$deadline" ] || fail "E2: the Supplier still answers 60 s after the pod failure"
        sleep 2
    done
    ok "E2 fault seen: the Supplier does not answer (${last%% *})"
    breakers 400
    recover
    echo "RESULT E2 spring_median_ms=$SPRING_MED spring_fastest_ms=$SPRING_LO r4j_fast_from=$R4J_FROM sccb_fast_from=$SCCB_FROM"
}

require_chaos_mesh
probe
case "$ID" in
E1) e1 ;;
E2) e2 ;;
*) fail "usage: $0 E1|E2" ;;
esac
echo "$ID OK"
