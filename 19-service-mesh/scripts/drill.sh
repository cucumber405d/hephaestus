#!/usr/bin/env bash
# Drills of 19 on kind (after deploy-local.sh): the same faults of Inventory met by Resilience4j in Ordering, by the
# mesh (waypoint timeout, retries, outlier detection), by both, or by nobody; weights under load; access checks.
#   scripts/drill.sh <1..6|all>
# 1 all Inventory pods answer 30 % 503         app none|r4j x mesh plain|resilient (4 runs; r4j+resilient = storm)
# 2 one of the two v1 pods answers 100 % 503   none/plain, r4j/plain (circuit breaker), r4j/resilient (storm),
#                                              none/resilient+outlier
# 3 one v1 pod holds every call 3 s            none/plain, r4j/plain, none/resilient (timeouts)
# 4 weights 90/10 -> 50/50 -> 0/100 every 20 s under load, no faults
# 5 mTLS and authorization checks as a table
# 6 every Inventory pod answers 100 % 503      none/resilient (3 attempts), r4j-retry/resilient (retries in both
#                                              layers: up to 3 x 3 = 9, the storm), r4j/resilient (circuit breaker)
# Every run: reset faults, set the modes, restart Ordering (fresh circuit breaker, warm JIT with 15 s of load), set
# the faults, 60 s of orders at 20/s through the Gateway (k6 pod), read the counters. Faults are reset on exit.
# Results: target/drills/<time>/results.md (+ raw.csv, access.md, k6 logs). Numbers from kind on a laptop: n=1.
set -Eeuo pipefail
cd "$(dirname "$0")/.."   # 19-service-mesh
source scripts/lib.sh
WHAT="${1:?drill 1..6|all}"
LOAD_IMAGE="${LOAD_IMAGE:-grafana/k6:${K6_VERSION:-2.4.0}}"
DURATION="${DURATION:-60s}"
RATE="${RATE:-20}"
OUT="target/drills/$(date +%Y%m%d-%H%M%S)"
RAW="$OUT/raw.csv"
mkdir -p "$OUT"
echo "scenario,app,mesh,faults,orders_ok,errors_pct,p99_ms,inventory_received,mesh_retries,ejections,split,status" > "$RAW"
trap 'echo "FAIL  line $LINENO: $BASH_COMMAND" >&2' ERR
# On exit: no faults, plain route, no outlier detection, Ordering back to mode none (a drill leaves it in r4j with
# the circuit breaker possibly open, which would fail anything that goes through Ordering next)
restore() {
    faults_reset_all
    scripts/route.sh 100 0 plain >/dev/null 2>&1 || true
    k delete destinationrule inventory-v1 inventory-v2 --ignore-not-found >/dev/null 2>&1 || true
    k set env deploy/ordering ORDERING_INVENTORY_RESILIENCE=none ORDERING_INVENTORY_CIRCUITBREAKER- >/dev/null 2>&1 || true
    k rollout status deploy/ordering --timeout=300s >/dev/null 2>&1 || true
}
trap restore EXIT

probe drill >/dev/null
probe gateway >/dev/null
probe ordering >/dev/null

# k6 <name> <duration>: orders through the Gateway; prints the summary JSON (empty when k6 failed)
k6() {
    k delete pod "k6-$1" --ignore-not-found >/dev/null
    k run "k6-$1" -i --restart=Never --image="$LOAD_IMAGE" --env=BASE=http://gateway --env="DURATION=$2" \
        --env="RATE=$RATE" --env=SUMMARY_STDOUT=1 -- run --quiet - < scripts/load.js > "$OUT/$1.k6.log" 2>&1 || true
    k delete pod "k6-$1" --ignore-not-found >/dev/null
    sed -n 's/^SUMMARY //p' "$OUT/$1.k6.log" | tr -d '\r' | tail -1
}

# summary_field <json> <orders_ok|errors_pct|p99_ms>
summary_field() {
    python3 -c 'import json, sys
m = json.loads(sys.argv[1]); f = sys.argv[2]
if f == "orders_ok": print(int(m.get("orders_ok", {}).get("values", {}).get("count", 0)))
elif f == "errors_pct": print(round(100 * m["orders_failed"]["values"]["rate"], 2))
elif f == "p99_ms": print(round(m["http_req_duration"]["values"]["p(99)"], 1))' "$1" "$2"
}

set_modes() {   # set_modes <none|r4j> <plain|resilient|resilient+outlier> [w1 w2]
    local app="$1" mesh="$2" w1="${3:-100}" w2="${4:-0}"
    case "$mesh" in
        plain) scripts/route.sh "$w1" "$w2" plain >/dev/null ;;
        resilient|resilient+outlier) scripts/route.sh "$w1" "$w2" resilient >/dev/null ;;
    esac
    if [ "$mesh" = resilient+outlier ]; then
        kubectl apply -f k8s/mesh/outlier.yaml >/dev/null
    else
        k delete destinationrule inventory-v1 inventory-v2 --ignore-not-found >/dev/null
    fi
    # r4j-retry: Resilience4j retries without its circuit breaker (drill 6: the storm of two retrying layers)
    if [ "$app" = r4j-retry ]; then
        k set env deploy/ordering ORDERING_INVENTORY_RESILIENCE=r4j ORDERING_INVENTORY_CIRCUITBREAKER=false >/dev/null
    else
        k set env deploy/ordering "ORDERING_INVENTORY_RESILIENCE=$app" ORDERING_INVENTORY_CIRCUITBREAKER- >/dev/null
    fi
    k rollout restart deploy/ordering >/dev/null
    k rollout status deploy/ordering --timeout=300s >/dev/null
    sleep 5
}

# run <scenario> <app> <mesh> <faults description> <fault command...>
run() {
    local scenario="$1" app="$2" mesh="$3" desc="$4"; shift 4
    local name="s$scenario-$app-${mesh//+/-}"
    echo "==> scenario $scenario: app $app, mesh $mesh, faults: $desc"
    faults_reset_all
    set_modes "$app" "$mesh"
    k6 "$name-warmup" 15s >/dev/null
    "$@"
    local received0 retries0 ejections0 summary
    received0=$(received_total)
    retries0=$(waypoint_stat 'upstream_rq_retry$')
    ejections0=$(waypoint_stat 'outlier_detection.ejections_enforced_total$')
    summary=$(k6 "$name" "$DURATION")
    local received=$(( $(received_total) - received0 ))
    local retries=$(( $(waypoint_stat 'upstream_rq_retry$') - retries0 ))
    local ejections=$(( $(waypoint_stat 'outlier_detection.ejections_enforced_total$') - ejections0 ))
    faults_reset_all
    if [ -z "$summary" ]; then
        echo "$scenario,$app,$mesh,$desc,,,,,,,,failed: no k6 summary (see $name.k6.log)" >> "$RAW"
        echo "      failed: no k6 summary"
        return
    fi
    local row
    row="$scenario,$app,$mesh,$desc,$(summary_field "$summary" orders_ok),$(summary_field "$summary" errors_pct)"
    row="$row,$(summary_field "$summary" p99_ms),$received,$retries,$ejections,,ok"
    echo "$row" >> "$RAW"
    echo "      $row"
}

all_pods() { scripts/faults.sh all "$1" "$2" >/dev/null; }
one_v1() { scripts/faults.sh one v1 "$1" "$2" >/dev/null; }

scenario1() {
    run 1 none plain "all 30% 503" all_pods 0.3 0
    run 1 r4j plain "all 30% 503" all_pods 0.3 0
    run 1 none resilient "all 30% 503" all_pods 0.3 0
    run 1 r4j resilient "all 30% 503" all_pods 0.3 0
}
scenario2() {
    run 2 none plain "one v1 pod 100% 503" one_v1 1.0 0
    run 2 r4j plain "one v1 pod 100% 503" one_v1 1.0 0
    run 2 r4j resilient "one v1 pod 100% 503" one_v1 1.0 0
    run 2 none resilient+outlier "one v1 pod 100% 503" one_v1 1.0 0
}
scenario3() {
    run 3 none plain "one v1 pod 3000 ms" one_v1 0.0 3000
    run 3 r4j plain "one v1 pod 3000 ms" one_v1 0.0 3000
    run 3 none resilient "one v1 pod 3000 ms" one_v1 0.0 3000
}
scenario6() {
    run 6 none resilient "all 100% 503" all_pods 1.0 0
    run 6 r4j-retry resilient "all 100% 503" all_pods 1.0 0
    run 6 r4j resilient "all 100% 503" all_pods 1.0 0
}
scenario4() {
    echo "==> scenario 4: weights 90/10 -> 50/50 -> 0/100 under load"
    faults_reset_all
    set_modes none plain 90 10
    k6 s4-warmup 15s >/dev/null
    local v1_0 v2_0 summary
    v1_0=$(received_by_version v1)
    v2_0=$(received_by_version v2)
    ( sleep 20; scripts/route.sh 50 50 plain >/dev/null; sleep 20; scripts/route.sh 0 100 plain >/dev/null ) &
    summary=$(k6 s4 "$DURATION")
    wait
    local v1=$(( $(received_by_version v1) - v1_0 )) v2=$(( $(received_by_version v2) - v2_0 ))
    scripts/route.sh 100 0 plain >/dev/null
    if [ -z "$summary" ]; then
        echo "4,none,plain,weights 90/10 -> 50/50 -> 0/100,,,,,,,,failed: no k6 summary" >> "$RAW"
        return
    fi
    echo "4,none,plain,weights 90/10 -> 50/50 -> 0/100,$(summary_field "$summary" orders_ok),$(summary_field "$summary" errors_pct),$(summary_field "$summary" p99_ms),$((v1 + v2)),0,0,v1 $v1 / v2 $v2,ok" >> "$RAW"
    tail -1 "$RAW" | sed 's/^/      /'
}
scenario5() {
    echo "==> scenario 5: access"
    kubectl get namespace "$OUTSIDE_NS" >/dev/null 2>&1 || kubectl create namespace "$OUTSIDE_NS" >/dev/null
    probe default "$OUTSIDE_NS" >/dev/null
    local v1 stock="-H 'API-Version: 2' http://inventory/api/stock/ANVIL-01"
    v1=$(inventory_ips v1 | sed -n 1p)
    {
        echo "| caller | request | expected | got |"
        echo "|---|---|---|---|"
        echo "| pod outside the mesh | ordering (no authorization policy) | reset (STRICT) | $(as_outside "curl -s -o /dev/null -w '%{http_code}' -m 5 http://ordering.$NS/api/orders/availability/BULK-01 || true") |"
        echo "| pod outside the mesh | gateway → stock (PERMISSIVE edge) | 200 | $(as_outside "curl -s -o /dev/null -w '%{http_code}' -m 5 -H 'API-Version: 2' http://gateway.$NS/api/stock/ANVIL-01 || true") |"
        echo "| gateway | GET inventory stock | 200 | $(http_as gateway "$stock") |"
        echo "| gateway | POST reservation | 403 (L7) | $(http_as gateway "-X POST -H 'Content-Type: application/json' -d '{}' http://inventory/api/reservations") |"
        echo "| ordering | GET inventory stock | 200 | $(http_as ordering "$stock") |"
        echo "| drill | GET inventory stock | 403 (L7) | $(http_as drill "$stock") |"
        echo "| drill | pod:8081 faults | 200 | $(http_as drill "http://$v1:8081/actuator/faults") |"
        echo "| ordering | pod:8081 faults | reset (L4) | $(http_as ordering "http://$v1:8081/actuator/faults") |"
        echo "| ordering | pod:8080 stock, bypassing the waypoint | reset (L4) | $(http_as ordering "-H 'API-Version: 2' http://$v1:8080/api/stock/ANVIL-01") |"
    } > "$OUT/access.md"
    cat "$OUT/access.md"
}

case "$WHAT" in
    1) scenario1 ;; 2) scenario2 ;; 3) scenario3 ;; 4) scenario4 ;; 5) scenario5 ;; 6) scenario6 ;;
    all) scenario1; scenario2; scenario3; scenario6; scenario4; scenario5 ;;
    *) fail "unknown drill $WHAT" ;;
esac
python3 scripts/drill_report.py "$RAW" > "$OUT/results.md"
cat "$OUT/results.md"
echo "results: $OUT/results.md"
