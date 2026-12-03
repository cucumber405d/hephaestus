# Shared helpers of the 20 cluster scripts (sourced). Probe pods: long-running curl pods, one per service account,
# so checks run as a known mesh identity without a pod start per request (as in 19).
NS=hephaestus-20
CURL_IMAGE="${CURL_IMAGE:-curlimages/curl:8.17.0}"
LOAD_IMAGE="${LOAD_IMAGE:-grafana/k6:${K6_VERSION:-2.4.0}}"
INGRESS="${INGRESS:-http://127.0.0.1}"
HOST=delivery.localtest.me

k() { MSYS_NO_PATHCONV=1 kubectl -n "$NS" "$@"; }
ok() { echo "ok    $*"; }
fail() { echo "FAIL  $*" >&2; exit 1; }
# status code through the ingress; 000 when curl itself failed (never an exit under set -e)
code() { curl -s -o /dev/null -w '%{http_code}' -H "Host: $HOST" "$@" || true; }
now() { date +%s; }

# probe <sa>: makes sure the probe pod for a service account runs
probe() {
    local sa="$1" name="probe-$1"
    if ! k get pod "$name" >/dev/null 2>&1; then
        k run "$name" --image="$CURL_IMAGE" --restart=Never \
            --overrides="{\"spec\":{\"serviceAccountName\":\"$sa\"}}" --command -- sleep 86400 >/dev/null
    fi
    k wait --for=condition=Ready "pod/$name" --timeout=120s >/dev/null
}

# as <sa> <shell command>: runs the command in the probe pod of that service account
as() {
    local sa="$1"; shift
    k exec "probe-$sa" -- sh -c "$*" | tr -d '\r'
}

# --- Rollouts -----------------------------------------------------------------------------------------------------
# rollout_field <rollout> <jsonpath under .status>, e.g. phase, stableRS, currentPodHash, abort
rollout_field() { k get rollout "$1" -o "jsonpath={.status.$2}" | tr -d '\r'; }

# wait_phase <rollout> <phase> <seconds>: waits for the phase (Healthy, Degraded, Paused, Progressing); returns 1 on
# timeout. Healthy also needs the new revision to be the stable one.
wait_phase() {
    local r="$1" want="$2" deadline=$(( $(now) + $3 )) phase
    while [ "$(now)" -lt "$deadline" ]; do
        phase=$(rollout_field "$r" phase)
        if [ "$phase" = "$want" ]; then
            [ "$want" != Healthy ] || [ "$(rollout_field "$r" stableRS)" = "$(rollout_field "$r" currentPodHash)" ] && return 0
        fi
        sleep 5
    done
    echo "      $r: phase $(rollout_field "$r" phase), message: $(rollout_field "$r" message)" >&2
    return 1
}

# reconciled <rollout>: waits until the controller has seen the latest spec (status.observedGeneration ==
# metadata.generation), so a phase read right after a patch is not the phase of the previous revision
reconciled() {
    local r="$1" deadline=$(( $(now) + 60 )) seen
    while true; do
        seen=$(k get rollout "$r" -o 'jsonpath={.status.observedGeneration}' | tr -d '\r')
        # older controllers wrote a spec hash here, not a number: then only give the controller a moment
        case "$seen" in ''|*[!0-9]*) sleep 3; return 0 ;; esac
        [ "$seen" = "$(k get rollout "$r" -o 'jsonpath={.metadata.generation}' | tr -d '\r')" ] && return 0
        [ "$(now)" -lt "$deadline" ] || { echo "      $r: controller did not observe the change in 60 s" >&2; return 1; }
        sleep 1
    done
}

# settle <rollout>: brings a rollout to Healthy at once whatever state a drill left it in (aborted, paused, half way):
# clears the abort and promotes fully, skipping steps and analysis (kubectl argo rollouts promote --full)
settle() {
    local r="$1"
    reconciled "$r" || true
    if [ "$(rollout_field "$r" phase)" != Healthy ] || [ "$(rollout_field "$r" stableRS)" != "$(rollout_field "$r" currentPodHash)" ]; then
        k patch rollout "$r" --subresource=status --type=merge -p '{"status":{"abort":false,"promoteFull":true}}' >/dev/null
    fi
    wait_phase "$r" Healthy 300
}

# set_inventory_version <v>: a new Inventory release = a new pod template (env INVENTORY_VERSION, index checked)
set_inventory_version() {
    [ "$(k get rollout inventory -o 'jsonpath={.spec.template.spec.containers[0].env[2].name}')" = INVENTORY_VERSION ] \
        || fail "env[2] of Rollout inventory is not INVENTORY_VERSION"
    k patch rollout inventory --type=json \
        -p "[{\"op\":\"replace\",\"path\":\"/spec/template/spec/containers/0/env/2/value\",\"value\":\"$1\"}]" >/dev/null
    reconciled inventory
}

# set_ordering_mark <text|"">: a new Ordering release without a behaviour change (annotation on the pod template);
# "" removes the annotation, back to the template of the manifests
set_ordering_mark() {
    local value="null"
    [ -z "$1" ] || value="\"$1\""
    k patch rollout ordering --type=merge \
        -p "{\"spec\":{\"template\":{\"metadata\":{\"annotations\":{\"hephaestus.io/release\":$value}}}}}" >/dev/null
    reconciled ordering
}

# route_weights: "inventory-stable=100 inventory-canary=0"
route_weights() {
    k get httproute inventory -o 'jsonpath={range .spec.rules[0].backendRefs[*]}{.name}={.weight} {end}' \
        | tr -d '\r' | sed 's/ $//'
}

# inventory_ips [stable|canary]: Running pod IPs of Inventory, optionally of one ReplicaSet of the Rollout
inventory_ips() {
    local selector="app.kubernetes.io/name=inventory" hash=""
    case "${1:-}" in
        stable) hash=$(rollout_field inventory stableRS) ;;
        canary) hash=$(rollout_field inventory currentPodHash) ;;
    esac
    [ -z "$hash" ] || selector="$selector,rollouts-pod-template-hash=$hash"
    # Running and not being deleted: a pod scaled down after an abort is still Running for its grace period, but its
    # ztunnel resets new connections (curl exit 56)
    k get pods -l "$selector" --field-selector=status.phase=Running \
        -o jsonpath='{range .items[*]}{.status.podIP} {.metadata.deletionTimestamp}{"\n"}{end}' \
        | tr -d '\r' | awk 'NF == 1 {print $1}'
}

# canary_ready_count: Ready pods of the canary ReplicaSet (0 when there is no canary)
canary_ready_count() {
    local hash; hash=$(rollout_field inventory currentPodHash)
    [ "$hash" != "$(rollout_field inventory stableRS)" ] || { echo 0; return; }
    k get pods -l "app.kubernetes.io/name=inventory,rollouts-pod-template-hash=$hash" \
        -o jsonpath='{range .items[*]}{.status.conditions[?(@.type=="Ready")].status}{"\n"}{end}' | grep -c True || true
}

# --- faults (19's actuator endpoint, through the management port as the drill account) ------------------------
faults_on() {
    as drill "curl -s -o /dev/null -w '%{http_code}' -X POST -H 'Content-Type: application/json' \
        -d '{\"errorRate\":$2,\"delayMs\":$3}' http://$1:8081/actuator/faults" | grep -q 200 \
        || fail "faults on $1"
}
faults_off() { as drill "curl -s -o /dev/null -X DELETE http://$1:8081/actuator/faults" || true; }
faults_reset_all() {
    local ip
    for ip in $(inventory_ips); do faults_off "$ip"; done
}

# versions_seen <n>: n stock reads as Gateway through Service inventory; prints "v1 <count>\nv2 <count>"
versions_seen() {
    as gateway "for i in \$(seq 1 $1); do
        curl -s -D - -o /dev/null -H 'API-Version: 2' http://inventory/api/stock/ANVIL-01 \
            | tr -d '\r' | sed -n 's/^[Xx]-[Ii]nventory-[Vv]ersion: //p'
    done | sort | uniq -c | awk '{print \$2, \$1}'"
}

# --- load ----------------------------------------------------------------------------------------------------
# k6_start <name> <duration> <rate> <logfile>: orders through the Gateway in a k6 pod, in the background
k6_start() {
    k delete pod "k6-$1" --ignore-not-found >/dev/null
    ( k run "k6-$1" -i --restart=Never --image="$LOAD_IMAGE" --env=BASE=http://gateway --env="DURATION=$2" \
        --env="RATE=$3" --env=SUMMARY_STDOUT=1 -- run --quiet - < scripts/load.js > "$4" 2>&1 || true ) &
    K6_PID=$!
    local deadline=$(( $(now) + 180 ))
    until [ "$(k get pod "k6-$1" -o 'jsonpath={.status.phase}' 2>/dev/null | tr -d '\r')" = Running ]; do
        [ "$(now)" -lt "$deadline" ] || fail "k6 pod k6-$1 is not running (see $4)"
        sleep 2
    done
}
# k6_running <name>: 0 while the load pod still runs
k6_running() { [ "$(k get pod "k6-$1" -o 'jsonpath={.status.phase}' 2>/dev/null | tr -d '\r')" = Running ]; }
# k6_stop <name>: ends the load early (the summary is lost) and reaps the background kubectl
k6_stop() {
    k delete pod "k6-$1" --ignore-not-found --wait=false >/dev/null 2>&1 || true
    wait "${K6_PID:-}" 2>/dev/null || true
}
# k6_wait <name>: waits for a k6 run to finish; prints its summary JSON (empty when k6 failed)
k6_wait() {
    wait "${K6_PID:-}" 2>/dev/null || true
    k delete pod "k6-$1" --ignore-not-found >/dev/null 2>&1 || true
    sed -n 's/^SUMMARY //p' "$2" | tr -d '\r' | tail -1
}

# --- Prometheus ---------------------------------------------------------------------------------------------
prom() {   # prom <PromQL>: the first value of an instant query (empty when none), through the API server's service proxy
    local q
    q=$(python3 -c 'import sys, urllib.parse; print(urllib.parse.quote(sys.argv[1], safe=""))' "$1" | tr -d '\r')
    MSYS_NO_PATHCONV=1 kubectl get --raw \
        "/api/v1/namespaces/monitoring/services/kube-prometheus-stack-prometheus:http-web/proxy/api/v1/query?query=$q" \
        | python3 -c 'import json, sys; r = json.load(sys.stdin)["data"]["result"]; print(r[0]["value"][1] if r else "")' | tr -d '\r'
}

# count <PromQL vector selector body> <seconds>: increase of istio_requests_total over the last seconds, rounded
# (empty when the query failed), e.g. count 'destination_service_name=~"inventory.*"' 120
count() {
    local v
    v=$(prom "sum(increase(istio_requests_total{reporter=\"waypoint\",destination_service_namespace=\"$NS\",$1}[${2}s]))" 2>/dev/null) || true
    [ -z "$v" ] || python3 -c "print(round(float('$v')))" | tr -d '\r'
}

# --- alerts --------------------------------------------------------------------------------------------------
# sink_match <firing|resolved>: reads alert-sink's log on stdin; 0 when one webhook body (one notification) is about the
# page alert of Inventory with that status. The echo server logs the body as a JSON string (quotes escaped):
# backslashes and blanks are dropped, then the log is cut at every "receiver" (one per body), so pieces of different
# notifications never combine.
sink_match() {
    tr -d '\r\n\\ ' | awk -v st="$1" '{
        n = split($0, parts, /"receiver":/)
        for (i = 2; i <= n; i++)
            if (index(parts[i], "\"status\":\"" st "\"") && index(parts[i], "\"alertname\":\"InventoryAvailability\"") \
                && index(parts[i], "\"sloth_severity\":\"page\"")) found = 1
    } END { exit !found }'
}

# sink_seen <since-seconds> <firing|resolved>: sink_match over the last seconds of alert-sink's log
sink_seen() {
    k logs deploy/alert-sink --since="${1}s" 2>/dev/null | sink_match "$2"
}
