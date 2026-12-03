#!/usr/bin/env bash
# Drills of 20 on kind (after deploy-local.sh), all under the same load: k6 orders through the Gateway at RATE/s
# (default 10) for the whole run, so every Inventory release sees real traffic and the analysis has data.
#   scripts/drill.sh <1..4|all>
# 1 good release v2: when each canary weight (10/30/60 %) is reached and when v2 is stable; Inventory 5xx and the
#   share of failed orders (Gateway -> Ordering) over the release
# 2 bad release v3, 30 % 503 on the canary pods once they are Ready: time to abort; Inventory 5xx in that window,
#   then the same faults on every pod for as long - the blast radius the canary saved
# 3 blue-green Ordering: when the preview Job passed, when the active Service switched; failed orders meanwhile
# 4 error budget burn: 30 % 503 on every pod until the page alert reaches alert-sink, its burn rate, then the reset
#   until resolved
# Counts come from Prometheus (the waypoint's istio_requests_total). On exit: load stopped, faults reset, both Rollouts
# promoted back to the manifests. Results: target/drills/<time>/results.md (+ raw.csv, k6.log). kind on a laptop: n=1.
set -Eeuo pipefail
cd "$(dirname "$0")/.."   # 20-progressive-delivery
source scripts/lib.sh
WHAT="${1:?drill 1..4|all}"
RATE="${RATE:-10}"
OUT="target/drills/$(date +%Y%m%d-%H%M%S)"
RAW="$OUT/raw.csv"
mkdir -p "$OUT"
echo "scenario,metric,value,unit,note" > "$RAW"
trap 'echo "FAIL  line $LINENO: $BASH_COMMAND" >&2' ERR
restore() {
    k6_stop drill
    faults_reset_all
    set_inventory_version v1 2>/dev/null || true
    set_ordering_mark "" 2>/dev/null || true
    settle inventory >/dev/null 2>&1 || true
    settle ordering >/dev/null 2>&1 || true
}
trap restore EXIT

row() {   # row <scenario> <metric> <value> <unit> [note]
    echo "$1,$2,$3,$4,${5:-}" >> "$RAW"
    echo "      $2: ${3:-—}${4:+ $4}${5:+  ($5)}"
}
# share <service regex> <seconds>: percent of 5xx among the requests to those Services (empty when unknown); the regex
# is anchored by Prometheus: "ordering" is the active Service only, without the preview Job's reads
share() {
    local all bad
    all=$(count "destination_service_name=~\"$1\"" "$2"); bad=$(count "destination_service_name=~\"$1\",response_code=~\"5..\"" "$2")
    if [ -n "$all" ] && [ -n "$bad" ] && [ "$all" -gt 0 ]; then
        python3 -c "print(round(100 * $bad / $all, 2))" | tr -d '\r'
    fi
    return 0   # an empty value is a dash in the report, not an error (no ERR trap line)
}
canary_weight() { route_weights | sed -n 's/.*inventory-canary=\([0-9]*\).*/\1/p'; }

scenario1() {
    echo "==> scenario 1: good release v2"
    faults_reset_all
    # from v1, whatever an earlier run left: a release to the version already stable would measure nothing
    set_inventory_version v1
    settle inventory >/dev/null
    local t0 w seen10="" seen30="" seen60="" healthy=""
    t0=$(now)
    set_inventory_version v2
    while [ "$(( $(now) - t0 ))" -lt 900 ]; do
        w=$(canary_weight)
        [ "$w" != 10 ] || [ -n "$seen10" ] || seen10=$(( $(now) - t0 ))
        [ "$w" != 30 ] || [ -n "$seen30" ] || seen30=$(( $(now) - t0 ))
        [ "$w" != 60 ] || [ -n "$seen60" ] || seen60=$(( $(now) - t0 ))
        [ "$(rollout_field inventory phase)" != Degraded ] || break
        if [ "$(rollout_field inventory phase)" = Healthy ] \
            && [ "$(rollout_field inventory stableRS)" = "$(rollout_field inventory currentPodHash)" ]; then
            healthy=$(( $(now) - t0 )); break
        fi
        sleep 3
    done
    local window=$(( $(now) - t0 ))
    row 1 "step 10 %" "$seen10" s "from the template change"
    row 1 "step 30 %" "$seen30" s
    row 1 "step 60 %" "$seen60" s
    if [ -n "$healthy" ]; then row 1 healthy "$healthy" s; else
        row 1 healthy "" s "failed: $(rollout_field inventory phase) $(rollout_field inventory message)"; fi
    row 1 "inventory requests" "$(count 'destination_service_name=~"inventory.*"' "$window")" ""
    row 1 "inventory 5xx" "$(count 'destination_service_name=~"inventory.*",response_code=~"5.."' "$window")" ""
    row 1 "orders failed" "$(share 'ordering' "$window")" pct "5xx of Service ordering (active) over the release"
}

scenario2() {
    echo "==> scenario 2: bad release v3, 30 % 503 on the canary"
    faults_reset_all
    set_inventory_version v2
    settle inventory >/dev/null
    local t0 ready tf window ip
    t0=$(now)
    set_inventory_version v3
    until [ "$(canary_ready_count)" -ge 1 ]; do [ "$(( $(now) - t0 ))" -lt 300 ] || fail "no Ready canary pod"; sleep 2; done
    ready=$(( $(now) - t0 ))
    row 2 "canary ready" "$ready" s "from the template change"
    for ip in $(inventory_ips canary); do faults_on "$ip" 0.3 0; done
    tf=$(now)
    if wait_phase inventory Degraded 420; then
        window=$(( $(now) - tf ))
        row 2 abort "$window" s "after the faults on the canary pods"
    else
        window=$(( $(now) - tf ))
        row 2 abort "" s "failed: not aborted in 420 s"
    fi
    row 2 "inventory requests" "$(count 'destination_service_name=~"inventory.*"' "$window")" "" "canary window (faults -> abort)"
    row 2 "inventory 5xx" "$(count 'destination_service_name=~"inventory.*",response_code=~"5.."' "$window")" ""
    set_inventory_version v2
    settle inventory >/dev/null
    faults_reset_all
    sleep 30
    echo "      the same faults on every pod for ${window} s"
    for ip in $(inventory_ips); do faults_on "$ip" 0.3 0; done
    sleep "$window"
    row 2 "inventory requests (all pods faulted)" "$(count 'destination_service_name=~"inventory.*"' "$window")" "" "same faults on every pod for as long"
    row 2 "inventory 5xx (all pods faulted)" "$(count 'destination_service_name=~"inventory.*",response_code=~"5.."' "$window")" ""
    faults_reset_all
}

scenario3() {
    echo "==> scenario 3: blue-green Ordering"
    faults_reset_all
    settle ordering >/dev/null
    local t0 before analysed="" switched="" pre
    before=$(k get svc ordering -o 'jsonpath={.spec.selector.rollouts-pod-template-hash}')
    t0=$(now)
    set_ordering_mark "drill-$t0"
    local hash; hash=$(rollout_field ordering currentPodHash)
    while [ "$(( $(now) - t0 ))" -lt 600 ]; do
        # only the pre-promotion run of this release (ordering-<new hash>-<revision>-pre), never a leftover
        pre=$(k get analysisrun -o jsonpath='{range .items[*]}{.metadata.name} {.status.phase}{"\n"}{end}' \
            | grep "^ordering-$hash-.*-pre " | tail -1 || true)
        case "$pre" in *Successful) [ -n "$analysed" ] || analysed=$(( $(now) - t0 )) ;; *Failed|*Error) break ;; esac
        if [ "$(k get svc ordering -o 'jsonpath={.spec.selector.rollouts-pod-template-hash}')" = "$hash" ]; then
            switched=$(( $(now) - t0 )); break
        fi
        sleep 2
    done
    local window=$(( $(now) - t0 + 30 ))
    sleep 30
    row 3 "preview analysis done" "$analysed" s "from the template change"
    if [ -n "$switched" ]; then row 3 "active switched" "$switched" s; else row 3 "active switched" "" s "failed: $pre"; fi
    row 3 "orders failed" "$(share 'ordering' "$window")" pct "5xx of Service ordering (active), release + 30 s"
}

scenario4() {
    echo "==> scenario 4: error budget burn"
    faults_reset_all
    local t0 fired="" tr resolved="" ip
    t0=$(now)
    until [ -z "$(prom 'ALERTS{alertname="InventoryAvailability",sloth_severity="page"}' 2>/dev/null || true)" ]; do
        [ "$(( $(now) - t0 ))" -lt 900 ] || fail "page alert still active from earlier scenarios"; sleep 15
    done
    t0=$(now)
    for ip in $(inventory_ips); do faults_on "$ip" 0.3 0; done
    while [ "$(( $(now) - t0 ))" -lt 600 ]; do
        if sink_seen $(( $(now) - t0 + 5 )) firing; then fired=$(( $(now) - t0 )); break; fi
        sleep 5
    done
    if [ -n "$fired" ]; then row 4 firing "$fired" s "page alert at alert-sink after 30 % 503 on every pod"; else
        row 4 firing "" s "failed: no page alert in 600 s"; fi
    row 4 "burn rate at firing" "$(prom 'max(slo:sli_error:ratio_rate5m{sloth_service="inventory"}) / 0.005' 2>/dev/null || true)" x "5-minute window"
    faults_reset_all
    tr=$(now)
    while [ "$(( $(now) - tr ))" -lt 600 ]; do
        if sink_seen $(( $(now) - tr + 5 )) resolved; then resolved=$(( $(now) - tr )); break; fi
        sleep 5
    done
    if [ -n "$resolved" ]; then row 4 resolved "$resolved" s "after the faults were reset"; else
        row 4 resolved "" s "failed: not resolved in 600 s"; fi
}

probe gateway
probe drill
k6_start drill 180m "$RATE" "$OUT/k6.log"
faults_reset_all
sleep 60   # warm JIT and fill the metrics windows
case "$WHAT" in
    1) scenario1 ;; 2) scenario2 ;; 3) scenario3 ;; 4) scenario4 ;;
    all) scenario1; scenario2; scenario3; scenario4 ;;
    *) fail "unknown drill $WHAT" ;;
esac
python3 scripts/drill_report.py "$RAW" > "$OUT/results.md"
cat "$OUT/results.md"
echo "results: $OUT/results.md"
