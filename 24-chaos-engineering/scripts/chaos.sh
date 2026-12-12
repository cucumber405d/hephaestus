#!/usr/bin/env bash
# One Chaos Mesh experiment of 24 against the 08 services: fresh Inventory (empty breaker windows), warm up, inject (chaos/<file>), check the hypothesis,
# remove the fault (also on FAIL or Ctrl+C), check recovery. Prints ok/FAIL lines, "<ID> OK" and one
# "RESULT <ID> key=value ..." line for scripts/drills.sh.
#   24-chaos-engineering/scripts/chaos.sh E1|E2|E3|E4|E5|E6|E7|W        (after scripts/deploy-local.sh)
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
    fresh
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
    fresh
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

e3() {
    fresh
    apply_chaos chaos/e3-supplier-503.yaml
    local last m before delta spring_calls r4j_calls sccb_calls
    last=$(fetch http://supplier/api/offers/ANVIL-01 | tail -1)
    [ "${last%% *}" = 503 ] || fail "E3: the Supplier still answers ${last%% *} for ANVIL-01"
    ok "E3 fault seen: the Supplier answers 503 for ANVIL-01"
    local per i c
    for m in $MECHANISMS; do
        before=$(calls)
        per=""
        for i in $(seq 1 12); do
            c=$(calls)
            ask "$m" ANVIL-01
            [ "$STATUS" = 200 ] && [ "$SOURCE" = cache ] || fail "E3 $m request $i: $STATUS $SOURCE (expected 200 from the cache)"
            per+="$(( $(calls) - c )) "
        done
        delta=$(( $(calls) - before ))
        echo "      $m Supplier calls per request: $per"
        case "$m" in
        spring) [ "$delta" -eq 36 ] || fail "E3 spring has no breaker: expected 36 Supplier calls, got $delta"; spring_calls=$delta ;;
        r4j) [ "$delta" -le 12 ] || fail "E3 r4j breaker should stop the calls: $delta Supplier calls"; r4j_calls=$delta ;;
        sccb) [ "$delta" -le 10 ] || fail "E3 sccb breaker should stop the calls: $delta Supplier calls"; sccb_calls=$delta ;;
        esac
        ok "E3 $m: 12 x cache, $delta calls reached the Supplier"
    done
    before=$(calls)
    ask spring NOPE-01
    delta=$(( $(calls) - before ))
    [ "$STATUS" = 404 ] && [ "$delta" -eq 1 ] || fail "E3: unknown offer must be one call and a 404, got $STATUS after $delta calls"
    ok "E3 a 404 is an answer: one call, not retried"
    recover
    echo "RESULT E3 spring_calls=$spring_calls r4j_calls=$r4j_calls sccb_calls=$sccb_calls"
}

e4() {
    fresh
    apply_chaos chaos/e4-redis-kill.yaml
    local i m live=0
    for i in $(seq 1 8); do
        for m in $MECHANISMS; do
            ask "$m" ANVIL-01
            [ "$STATUS" = 200 ] && [ "$SOURCE" = live ] || fail "E4 $m without Redis: $STATUS $SOURCE (expected live answers)"
            live=$(( live + 1 ))
        done
        sleep 1
    done
    ok "E4 while Redis was killed and restarting: $live of $live answers live"
    # Those live answers already refilled the new Redis. To see that a restarted Redis starts empty, kill it once more
    # and send nothing until it is back; then look into Redis itself.
    remove_all
    local before deadline pods keys
    before=$(k get pod -l app.kubernetes.io/name=redis -o jsonpath='{.items[0].metadata.uid}' | tr -d '\r')
    keys=$(k exec deploy/redis -- redis-cli dbsize | tr -d '\r')
    apply_chaos chaos/e4-redis-kill.yaml
    deadline=$(( $(now) + 120 ))
    # Until the killed pod is gone (not just terminating next to the new one) and the only one left is Ready
    while :; do
        pods=$(k get pod -l app.kubernetes.io/name=redis -o jsonpath='{range .items[*]}{.metadata.uid}{" "}{end}' | tr -d '\r')
        if [ "$(echo $pods | wc -w)" -eq 1 ] && [ "${pods% }" != "$before" ] \
            && k wait --for=condition=Ready pod -l app.kubernetes.io/name=redis --timeout=5s >/dev/null 2>&1; then
            break
        fi
        [ "$(now)" -lt "$deadline" ] || fail "E4: Redis was not replaced in 120 s (pods: $pods)"
        sleep 2
    done
    local after_keys
    after_keys=$(k exec deploy/redis -- redis-cli dbsize | tr -d '\r')
    [ "$after_keys" = 0 ] || fail "E4: the new Redis should start empty, it holds $after_keys keys (before the kill: $keys)"
    ok "E4 a killed Redis comes back empty: $keys keys before, 0 after (no persistence)"
    # Inventory's Redis client still holds the connection to the killed pod: its writes time out (and are swallowed,
    # "a broken cache must never break a live answer") until it has reconnected. Count the live answers that were not
    # cached, and the time until the cache works again.
    local started lost=0
    started=$(now)
    while :; do
        ask r4j ANVIL-01
        [ "$STATUS" = 200 ] && [ "$SOURCE" = live ] || fail "E4: a live answer expected after Redis is back, got $STATUS $SOURCE"
        [ "$(k exec deploy/redis -- redis-cli dbsize | tr -d '\r')" -ge 1 ] && break
        lost=$(( lost + 1 ))
        [ $(( $(now) - started )) -lt 60 ] || fail "E4: the cache still takes no writes 60 s after Redis is back ($lost live answers lost)"
        sleep 1
    done
    CACHE_BACK=$(( $(now) - started ))
    ok "E4 the cache took writes again after ${CACHE_BACK}s: $lost live answers were not cached (client reconnecting)"
    LOST=$lost
    apply_chaos chaos/e1-supplier-delay.yaml
    ask r4j ANVIL-01
    [ "$STATUS" = 200 ] && [ "$SOURCE" = cache ] || fail "E4: one live answer should refill the cache, got $STATUS $SOURCE"
    ok "E4 one live answer refilled the cache"
    recover
    echo "RESULT E4 live_answers_while_killed=$live lost_cache_writes=$LOST cache_back_after_s=$CACHE_BACK"
}

e6() {
    # DNSChaos rewrites /etc/resolv.conf inside the target container (after a backup next to it). Inventory runs with
    # readOnlyRootFilesystem, so the injection must fail: hardening and this kind of chaos exclude each other.
    fresh
    supported DNSChaos || fail "DNSChaos is unsupported on this cluster (chaos/capability.txt)"
    CHAOS_APPLIED+=(chaos/e6-supplier-dns.yaml)
    k apply -f chaos/e6-supplier-dns.yaml >/dev/null
    local deadline=$(( $(now) + 60 )) msg=""
    while [ "$(now)" -lt "$deadline" ]; do
        msg=$(k get dnschaos e6-supplier-dns -o jsonpath='{.status.experiment.containerRecords[*].events[*].message}' 2>/dev/null | tr -d '\r')
        case "$msg" in *"Read-only file system"*) break ;; esac
        sleep 3
    done
    case "$msg" in
    *"Read-only file system"*) ok "E6 not injected, as expected: /etc/resolv.conf cannot be rewritten in a read-only root filesystem" ;;
    *) fail "E6: expected the injection to fail on the read-only root filesystem, got: ${msg:-no event}" ;;
    esac
    ask spring ANVIL-01
    [ "$STATUS" = 200 ] && [ "$SOURCE" = live ] || fail "E6: the Supplier must still be reachable by name, got $STATUS $SOURCE"
    ok "E6 the Supplier is still reachable by name: the hardening held"
    recover
    echo "RESULT E6 injected=no reason=read-only-root-filesystem"
}

# live_series <mechanism> <n>: n requests, every answer 200 and live; sets TIMES
live_series() {
    local m=$1 n=$2 i
    TIMES=()
    for i in $(seq 1 "$n"); do
        ask "$m" ANVIL-01
        [ "$STATUS" = 200 ] && [ "$SOURCE" = live ] || fail "$ID $m request $i: $STATUS $SOURCE (expected 200 live)"
        TIMES+=("$MILLIS")
    done
}
p99() { printf '%s\n' "$@" | sort -n | awk '{ a[NR] = $1 } END { i = int(NR * 0.99); if (i < 1) i = 1; print a[i] }'; }

e5() {
    fresh
    local m out="" base under
    for m in $MECHANISMS; do
        live_series "$m" 30
        base="$(median "${TIMES[@]}")/$(p99 "${TIMES[@]}")"
        out+=" ${m}_base_ms=$base"
    done
    apply_chaos chaos/e5-inventory-cpu.yaml
    sleep 5
    for m in $MECHANISMS; do
        live_series "$m" 30
        under="$(median "${TIMES[@]}")/$(p99 "${TIMES[@]}")"
        ok "E5 $m: 30 x 200 live under CPU stress; median/p99 ms ${under} (without: $(echo "$out" | grep -o "${m}_base_ms=[0-9/]*" | cut -d= -f2))"
        out+=" ${m}_stress_ms=$under"
    done
    recover
    echo "RESULT E5$out"
}

e7() {
    fresh
    apply_chaos chaos/e7-inventory-time.yaml
    ask r4j ANVIL-01
    [ "$STATUS" = 200 ] && [ "$SOURCE" = live ] || fail "E7: a live answer expected, got $STATUS $SOURCE"
    ok "E7 Inventory answers live with its clock an hour behind"
    apply_chaos chaos/e1-supplier-delay.yaml
    local out fetched behind i
    out=$(fetch http://inventory/api/supply/r4j/ANVIL-01)
    echo "$out" | grep -q '"source":"cache"' || fail "E7: expected a cached answer with the Supplier slow: $(echo "$out" | head -1)"
    fetched=$(echo "$out" | sed -n 's/.*"fetchedAt":"\([^"]*\)".*/\1/p' | head -1)
    behind=$(( $(date -u +%s) - $(date -u -d "$fetched" +%s) ))
    [ "$behind" -ge 3500 ] && [ "$behind" -le 3800 ] || fail "E7: fetchedAt $fetched is ${behind}s behind the true time (expected ~3600)"
    ok "E7 the cached answer says fetchedAt $fetched: ${behind}s behind the true time (written with the shifted clock)"
    series r4j 12
    local from
    from=$(fast_from 300 "${TIMES[@]}")
    [ "$from" -le 12 ] || fail "E7 r4j: the breaker never opened (${TIMES[*]} ms)"
    ok "E7 r4j: the breaker opens as without the offset (at once from request $from)"
    remove_chaos chaos/e1-supplier-delay.yaml
    sleep 11
    ask r4j ANVIL-01
    [ "$STATUS" = 200 ] && [ "$SOURCE" = live ] || fail "E7: after the 10 s open interval the breaker should let a probe through: $STATUS $SOURCE"
    ok "E7 after 11 s the breaker let a probe through: the open interval is unchanged by the offset"
    recover
    echo "RESULT E7 fetched_behind_s=$behind r4j_fast_from=$from"
}

# workflow <file> <name> <accomplished|aborted> <seconds>: runs a workflow to its end and checks how it ended. The
# Workflow itself only says "Accomplished" either way; an abort shows on its entry node (condition Aborted, reason
# WorkflowAborted).
workflow() {
    local file=$1 name=$2 want=$3 limit=$4 started cond ended
    supported Workflow || fail "Workflow is unsupported on this cluster (chaos/capability.txt)"
    CHAOS_APPLIED+=("$file")
    started=$(now)
    k apply -f "$file" >/dev/null
    while :; do
        cond=$(k get workflow "$name" -o jsonpath='{range .status.conditions[?(@.status=="True")]}{.type}{" "}{end}' 2>/dev/null | tr -d '\r')
        case " $cond " in *" Accomplished "*) break ;; esac
        [ $(( $(now) - started )) -lt "$limit" ] || { wf_dump "$name"; fail "W: $name did not end in ${limit}s (status in target/$name.yaml)"; }
        sleep 3
    done
    WF_SECONDS=$(( $(now) - started ))
    wf_dump "$name"
    if k get workflownode -l "chaos-mesh.org/workflow=$name" \
        -o jsonpath='{range .items[*]}{range .status.conditions[?(@.reason=="WorkflowAborted")]}{.status}{end}{end}' 2>/dev/null \
        | grep -q True; then ended=aborted; else ended=accomplished; fi
    [ "$ended" = "$want" ] || fail "W: $name was $ended after ${WF_SECONDS}s, expected $want (nodes in target/$name.yaml)"
}
wf_dump() {
    mkdir -p target
    { k get workflow "$1" -o yaml; echo ---; k get workflownode -l "chaos-mesh.org/workflow=$1" -o yaml; } > "target/$1.yaml" 2>&1
}

w() {
    fresh
    # Found on the first runs: the steady state does NOT hold through this scenario. The status check fails right after
    # Redis is killed and aborts the workflow before "Supplier down" starts. Checked here, then the cause reproduced.
    workflow chaos/w-scenario.yaml w-scenario aborted 240
    local nodes
    nodes=$(k get workflownode -l chaos-mesh.org/workflow=w-scenario -o jsonpath='{range .items[*]}{.spec.templateName}{" "}{end}' | tr -d '\r')
    case " $nodes " in *" redis-killed "*) ;; *) fail "W: expected the abort while Redis was killed, nodes: $nodes" ;; esac
    case " $nodes " in *" supplier-down "*) fail "W: the workflow reached supplier-down, nodes: $nodes" ;; esac
    ok "W scenario aborted by its status check after ${WF_SECONDS}s, while Redis was killed (supplier-down never started)"
    local aborted_scenario=$WF_SECONDS
    remove_all
    # The cause: the slow Supplier left the r4j breaker open, and the cache it falls back to died with Redis.
    fresh
    apply_chaos chaos/e1-supplier-delay.yaml
    series r4j 12
    # Kill Redis right away, while the breaker is still open (10 s)
    apply_chaos chaos/e4-redis-kill.yaml
    ask r4j ANVIL-01
    [ "$STATUS" = 503 ] || fail "W cause: with the breaker open and Redis killed, expected 503, got $STATUS $SOURCE"
    ok "W cause reproduced: breaker open (Supplier slow a moment ago) + Redis killed = no fallback left, 503"
    remove_all
    fresh
    workflow chaos/w-abort.yaml w-abort aborted 90
    ok "W-abort: the failing status check aborted the workflow after ${WF_SECONDS}s"
    local aborted=$WF_SECONDS
    recover
    echo "RESULT W scenario_aborted_after_s=$aborted_scenario cause=breaker-open+cache-lost abort_check_after_s=$aborted"
}

require_chaos_mesh
probe
case "$ID" in
E1) e1 ;;
E2) e2 ;;
E3) e3 ;;
E4) e4 ;;
E5) e5 ;;
E6) e6 ;;
E7) e7 ;;
W) w ;;
*) fail "usage: $0 E1|E2|E3|E4|E5|E6|E7|W" ;;
esac
echo "$ID OK"
