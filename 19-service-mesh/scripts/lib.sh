# Shared helpers of the 19 cluster scripts (sourced). Probe pods: long-running curl pods, one per service account,
# so checks run as a known mesh identity ("probe-ordering" is cluster.local/ns/hephaestus-19/sa/ordering) without a
# pod start per request; "probe-outside" lives in a namespace outside the mesh.
NS=hephaestus-19
OUTSIDE_NS=hephaestus-19-outside
CURL_IMAGE="${CURL_IMAGE:-curlimages/curl:8.17.0}"
INGRESS="${INGRESS:-http://127.0.0.1}"
HOST=mesh.localtest.me

k() { MSYS_NO_PATHCONV=1 kubectl -n "$NS" "$@"; }
ok() { echo "ok    $*"; }
fail() { echo "FAIL  $*" >&2; exit 1; }
# status code through the ingress; 000 when curl itself failed (never an exit under set -e)
code() { curl -s -o /dev/null -w '%{http_code}' -H "Host: $HOST" "$@" || true; }

# probe <sa> [namespace]: makes sure the probe pod for a service account runs; prints its name
probe() {
    local sa="$1" ns="${2:-$NS}" name="probe-$1"
    if ! MSYS_NO_PATHCONV=1 kubectl -n "$ns" get pod "$name" >/dev/null 2>&1; then
        MSYS_NO_PATHCONV=1 kubectl -n "$ns" run "$name" --image="$CURL_IMAGE" --restart=Never \
            --overrides="{\"spec\":{\"serviceAccountName\":\"$sa\"}}" --command -- sleep 86400 >/dev/null
    fi
    MSYS_NO_PATHCONV=1 kubectl -n "$ns" wait --for=condition=Ready "pod/$name" --timeout=120s >/dev/null
    echo "$name"
}

# as <sa> <shell command>: runs the command in the probe pod of that service account
as() {
    local sa="$1"; shift
    MSYS_NO_PATHCONV=1 kubectl -n "$NS" exec "probe-$sa" -- sh -c "$*" | tr -d '\r'
}

# as_outside <shell command>: the same from a pod outside the mesh
as_outside() {
    MSYS_NO_PATHCONV=1 kubectl -n "$OUTSIDE_NS" exec probe-default -- sh -c "$*" | tr -d '\r'
}

# pod IPs of Inventory, optionally of one version
inventory_ips() {
    local selector="app.kubernetes.io/name=inventory${1:+,version=$1}"
    # Running and not being deleted: right after deploy-local.sh's rollout restart the old pods are still Running for
    # their grace period, but ztunnel resets new connections to them (curl 000 / exit 56)
    k get pods -l "$selector" --field-selector=status.phase=Running \
        -o jsonpath='{range .items[*]}{.status.podIP} {.metadata.deletionTimestamp}{"\n"}{end}' \
        | tr -d '\r' | awk 'NF == 1 {print $1}'
}

# faults_on <ip> <errorRate> <delayMs> | faults_off <ip>: through the management port, as the drill account
faults_on() {
    as drill "curl -s -o /dev/null -w '%{http_code}' -X POST -H 'Content-Type: application/json' \
        -d '{\"errorRate\":$2,\"delayMs\":$3}' http://$1:8081/actuator/faults" | grep -q 200 \
        || fail "faults on $1"
}
faults_off() {
    as drill "curl -s -o /dev/null -X DELETE http://$1:8081/actuator/faults" || true
}
faults_reset_all() {
    local ip
    for ip in $(inventory_ips); do faults_off "$ip"; done
}

# received_total: reservation requests that reached Inventory, summed over all pods
received_total() {
    local ip sum=0 n
    for ip in $(inventory_ips); do
        n=$(as drill "curl -s http://$ip:8081/actuator/prometheus" \
            | awk '/^inventory_reservations_received_total/ {s += $2} END {printf "%d", s}')
        sum=$((sum + n))
    done
    echo "$sum"
}

# reserve_many <n>: n reservations of BULK-01 as Ordering through Service inventory (fresh order ids);
# prints the count of answers per status code, e.g. "201 97\n503 3"
reserve_many() {
    as ordering "for i in \$(seq 1 $1); do
        id=\$(cat /proc/sys/kernel/random/uuid)
        curl -s -o /dev/null -w '%{http_code}\n' -X POST -H 'Content-Type: application/json' -H 'API-Version: 2' \
            -d \"{\\\"orderId\\\":\\\"\$id\\\",\\\"lines\\\":[{\\\"sku\\\":\\\"BULK-01\\\",\\\"quantity\\\":1}]}\" \
            http://inventory/api/reservations
    done | sort | uniq -c | awk '{print \$2, \$1}'"
}

# versions_seen <n>: n stock reads as Gateway through Service inventory; prints "v1 <count>\nv2 <count>"
versions_seen() {
    as gateway "for i in \$(seq 1 $1); do
        curl -s -D - -o /dev/null -H 'API-Version: 2' http://inventory/api/stock/ANVIL-01 \
            | tr -d '\r' | sed -n 's/^[Xx]-[Ii]nventory-[Vv]ersion: //p'
    done | sort | uniq -c | awk '{print \$2, \$1}'"
}

# waypoint_stat <regex>: sum of the waypoint's Envoy counters matching the regex (e.g. upstream_rq_retry$)
waypoint_stat() {
    k exec deploy/waypoint -- pilot-agent request GET stats 2>/dev/null | tr -d '\r' \
        | awk -F': ' -v re="$1" '$1 ~ re && $1 ~ /inventory/ {s += $2} END {printf "%d", s}'
}

# received_by_version <v1|v2>: like received_total, only the pods of one version
received_by_version() {
    local ip sum=0 n
    for ip in $(inventory_ips "$1"); do
        n=$(as drill "curl -s http://$ip:8081/actuator/prometheus" \
            | awk '/^inventory_reservations_received_total/ {s += $2} END {printf "%d", s}')
        sum=$((sum + n))
    done
    echo "$sum"
}

# http_as <sa> <curl arguments>: the status code of one request made as that service account (000: no answer)
http_as() {
    local sa="$1"; shift
    as "$sa" "curl -s -o /dev/null -w '%{http_code}' -m 5 $* || true"
}
