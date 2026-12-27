#!/usr/bin/env bash
# Incident drill on kind (after deploy-local.sh): something breaks under load, the page alert comes, somebody follows
# docs/runbooks/inventory-availability.md until customers get answers again. The times are written down.
#   scripts/incident.sh auto <release|pod|database|all>   the script follows the runbook itself (~10 minutes per cause)
#   scripts/incident.sh game                              a secret cause for a human: work in a second terminal
# Clock: break -> page (at alert-sink) -> diagnosis (the verdict of triage.sh) -> mitigation done -> recovered (the
# 1-minute error share in Prometheus is inside the objective again) -> resolved. Results: target/incidents/<time>.
# On exit the load stops and Inventory goes back to the manifests. kind on a laptop: n=1.
set -Eeuo pipefail
cd "$(dirname "$0")/.."   # 20-progressive-delivery
source scripts/lib.sh
MODE="${1:-}"
CAUSES=(release pod database)
case "$MODE" in
    auto) WHAT="${2:?release, pod, database or all}"
        case "$WHAT" in all) ;; release|pod|database) CAUSES=("$WHAT") ;; *) fail "unknown cause $WHAT" ;; esac ;;
    game) CAUSES=("${CAUSES[RANDOM % 3]}") ;;
    *) echo "usage: scripts/incident.sh auto <release|pod|database|all> | game" >&2; exit 2 ;;
esac
k get rollout inventory >/dev/null 2>&1 \
    || fail "20 is not on this cluster: platform/bootstrap.sh delivery, then 20-progressive-delivery/scripts/deploy-local.sh"
OUT="target/incidents/$(date +%Y%m%d-%H%M%S)"
RAW="$OUT/raw.csv"
mkdir -p "$OUT"
echo "cause,event,seconds,note" > "$RAW"
trap 'echo "FAIL  line $LINENO: $BASH_COMMAND" >&2' ERR

awake() { scripts/mitigate.sh database >/dev/null; }
restore() {
    echo "==> back to the manifests"
    k6_stop incident
    awake 2>/dev/null || true
    faults_reset_all 2>/dev/null || true
    set_inventory_version v1 2>/dev/null || true
    settle inventory >/dev/null 2>&1 || true
}
trap restore EXIT

event() {   # event <cause> <event> <seconds|""> [note]; in a game the cause stays secret until the end
    echo "$1,$2,$3,${4:-}" >> "$RAW"
    echo "      $2: ${3:-—} s${4:+  ($4)}"
}
# error_share: the share of 5xx in the last minute as the SLO sees it; empty when unknown
error_share() { prom 'max(slo:sli_error:ratio_rate1m{sloth_service="inventory"})' 2>/dev/null || true; }
within_objective() {
    local share; share=$(error_share)
    [ -n "$share" ] && python3 -c "import sys, math; v = float('$share'); sys.exit(0 if not math.isnan(v) and v < 0.005 else 1)"
}
quiet() {   # no page alert left over and no errors: the incident starts from a healthy service
    local deadline=$(( $(now) + 900 ))
    until [ -z "$(prom 'ALERTS{alertname="InventoryAvailability",sloth_severity="page"}' 2>/dev/null || true)" ] && within_objective; do
        [ "$(now)" -lt "$deadline" ] || fail "Inventory is not healthy before the incident"
        sleep 10
    done
}

break_release() {   # somebody promoted a bad release by hand and skipped the analysis
    local ip
    set_inventory_version "v$(( $(now) % 100000 ))"
    settle inventory >/dev/null
    for ip in $(inventory_ips); do faults_on "$ip" 0.4 0; done
}
break_pod() { faults_on "$(inventory_ips | head -1)" 1 0; }
break_database() { k annotate cluster.postgresql.cnpg.io inventory-db cnpg.io/hibernation=on --overwrite >/dev/null; }

wait_page() {   # wait_page <cause>
    while [ "$(( $(now) - T0 ))" -lt 600 ]; do
        if sink_seen $(( $(now) - T0 + 5 )) firing; then event "$1" page "$(( $(now) - T0 ))"; return 0; fi
        sleep 3
    done
    event "$1" page "" "failed: no page in 600 s"
    return 1
}
wait_recovered() {   # wait_recovered <cause> <seconds>
    local start; start=$(now)
    while [ "$(( $(now) - start ))" -lt "$2" ]; do
        if within_objective; then event "$1" recovered "$(( $(now) - T0 ))"; return 0; fi
        sleep 3
    done
    event "$1" recovered "" "failed: still failing after $2 s"
    return 1
}
wait_resolved() {   # wait_resolved <cause> <since>: the notification may have come while a person was typing
    local start="$2"
    while [ "$(( $(now) - start ))" -lt 900 ]; do
        if sink_seen $(( $(now) - start + 5 )) resolved; then event "$1" resolved "$(( $(now) - T0 ))"; return 0; fi
        sleep 5
    done
    event "$1" resolved "" "failed: not resolved in 900 s"
}

follow_runbook() {   # what a person does with the runbook in hand, without the time to think
    local cause="$1" found names=()
    found=$(scripts/triage.sh | tee "$OUT/triage-$cause.txt" | sed -n 's/^verdict: //p')
    event "$cause" diagnosis "$(( $(now) - T0 ))" "$found"
    case "$found" in
        release) scripts/mitigate.sh release >/dev/null ;;
        pod*) read -ra names <<< "${found#pod }"; scripts/mitigate.sh pod "${names[@]}" >/dev/null ;;
        database) scripts/mitigate.sh database >/dev/null ;;
        *) event "$cause" mitigation "" "failed: verdict $found"; return 0 ;;
    esac
    event "$cause" mitigation "$(( $(now) - T0 ))"
}

echo "==> a healthy Inventory under load"
probe gateway
probe drill
awake
faults_reset_all
set_inventory_version v1
settle inventory >/dev/null
k6_start incident 180m "${RATE:-10}" "$OUT/k6.log"
sleep 90
for cause in "${CAUSES[@]}"; do
    quiet
    if [ "$MODE" = game ]; then
        echo "==> it is all yours: something will break within three minutes"
        sleep $(( RANDOM % 150 + 10 ))
        "break_$cause"; T0=$(now)
        wait_page "$cause" || true
        echo
        echo "PAGE  InventoryAvailability: Inventory is burning its availability error budget"
        echo "      runbook: docs/runbooks/inventory-availability.md   (work in a second terminal, this one keeps the time)"
        wait_recovered "$cause" 3600 || true
        recovered=$(now)
        read -r -p "What was it (release, pod, database)? " answer
        note="named $answer"
        [ "$answer" != "$cause" ] || note="named correctly"
        event "$cause" diagnosis "" "$note"
    else
        echo "==> incident: $cause"
        "break_$cause"; T0=$(now)
        wait_page "$cause" || true
        follow_runbook "$cause"
        recovered=$(now)
        wait_recovered "$cause" 600 || true
    fi
    wait_resolved "$cause" "$recovered"
    # the drill account cleans what the mitigation may have left
    awake; faults_reset_all
done
code=0
python3 scripts/incident_report.py "$RAW" > "$OUT/results.md" || code=$?
cat "$OUT/results.md"
echo "results: $OUT/results.md"
[ "$code" = 0 ] || echo "FAIL  an incident was not brought to an end, or the cause was named wrongly" >&2
exit "$code"
