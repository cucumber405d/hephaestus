#!/usr/bin/env bash
# 23 live on kind: the stock precheck rolled out 10 -> 50 -> 100 % under load by editing the flag ConfigMap only,
# the order intake kill switch timed, and Argo CD leaving the edited flags alone.
# For each step: switch, wait until Ordering answers by the new flags (a sweep over c-0..c-99 changes and holds), then
# $STEP (60 s) of k6 load: every customer seen, none both on and off, the share within 5 p.p. of the step.
#   23-feature-flags/scripts/live.sh        (after scripts/deploy-local.sh; RESULTS=dir for the k6 output,
#                                            STEP=30s for shorter load steps, as in CI)
# Needs kubectl, curl, python3.
set -euo pipefail
cd "$(dirname "$0")/.."   # 23-feature-flags
source scripts/lib.sh
OUT="${RESULTS:-target/live}"
STEP="${STEP:-60s}"
mkdir -p "$OUT"
flags() { scripts/flags.sh --kube "$@" >/dev/null; }

# await_sweep <limit-seconds> <condition on $on, e.g. '[ "$on" -eq 0 ]'>: sweeps until the condition holds on two
# sweeps in a row with the same count; prints "<seconds it took> <count>" (it runs in $(...), so no variables)
await_sweep() {
    local deadline=$(( $(now) + $1 )) started last=-1 on
    started=$(now)
    while :; do
        on=$(sweep)
        if eval "$2" && [ "$on" = "$last" ]; then
            echo "$(( $(now) - started )) $on"
            return 0
        fi
        last=$on
        [ "$(now)" -lt "$deadline" ] || { echo "      last sweep: $on customers on" >&2; return 1; }
        sleep 2
    done
}

# load_step <percent>: $STEP of k6 in the cluster; checks the step and prints the share
load_step() {
    local log="$OUT/k6-$1.log"
    k delete pod k6-flags --ignore-not-found >/dev/null
    k run k6-flags -i --rm --restart=Never --image="$LOAD_IMAGE" --env=BASE=http://gateway --env=RATE=20 \
        --env="DURATION=$STEP" -- run --quiet - < scripts/load.js > "$log" 2>&1 || true
    python3 scripts/live_check.py "$1" "$log" | tr -d '\r'
}

echo "==> flags from git, precheck at 0 %"
flags reset
flags set order-stock-precheck 0
r=$(await_sweep 240 '[ "$on" -eq 0 ]') || fail "precheck 0 % never took effect"
ok "precheck 0 %: no customer in it (took ${r% *}s)"

previous=0
for percent in 10 50 100; do
    echo "==> rollout $percent %"
    flags set order-stock-precheck "$percent"
    if [ "$percent" = 100 ]; then
        r=$(await_sweep 240 '[ "$on" -eq 100 ]') || fail "precheck 100 % never took effect"
    else
        r=$(await_sweep 240 "[ \"\$on\" -ne $previous ]") || fail "precheck $percent % never took effect"
    fi
    t=${r% *}
    previous=${r#* }
    share=$(load_step "$percent") || fail "step $percent %: see $OUT/k6-$percent.log"
    ok "precheck $percent %: effect after ${t}s, $share % of 100 customers on under load, none flipped"
done

echo "==> kill switch"
flags set order-intake off
started=$(now)
until [ "$(order_as c-0 | cut -d' ' -f1)" = 503 ]; do
    [ $(( $(now) - started )) -lt 240 ] || fail "intake off: no 503 within 240 s"
    sleep 1
done
off_after=$(( $(now) - started ))
flags set order-intake on
started=$(now)
until [ "$(order_as c-0 | cut -d' ' -f1)" = 409 ]; do
    [ $(( $(now) - started )) -lt 240 ] || fail "intake on: still paused after 240 s"
    sleep 1
done
ok "kill switch: first 503 after ${off_after}s, intake back after $(( $(now) - started ))s"

echo "==> Argo CD leaves the switched flags alone"
MSYS_NO_PATHCONV=1 kubectl -n argocd annotate application feature-flags argocd.argoproj.io/refresh=hard --overwrite >/dev/null
started=$(now)
while [ -n "$(kubectl -n argocd get application feature-flags -o 'jsonpath={.metadata.annotations.argocd\.argoproj\.io/refresh}')" ]; do
    [ $(( $(now) - started )) -lt 120 ] || fail "Argo CD did not refresh feature-flags in 120 s"
    sleep 2
done
sync=$(kubectl -n argocd get application feature-flags -o 'jsonpath={.status.sync.status}')
[ "$sync" = Synced ] || fail "feature-flags is $sync after the hard refresh: the flag data must be ignored"
k get configmap feature-flags -o 'jsonpath={.data.flags\.json}' | python3 -c '
import json, sys
targeting = json.load(sys.stdin)["flags"]["order-stock-precheck"]["targeting"]
sys.exit(0 if targeting == {"fractional": [["on", 100], ["off", 0]]} else 1)' || fail "the ConfigMap lost the switched flags"
ok "hard refresh: Synced, the ConfigMap still holds precheck 100 %"

flags reset
echo "LIVE OK"
