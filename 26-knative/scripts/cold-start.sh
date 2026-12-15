#!/usr/bin/env bash
# Cold start from zero, measured: for each catalog variant and the function, N times — wait until the service has no
# pod, then time one request until its answer. The images are pulled onto every kind node first, so the numbers are
# the start, not the download. Results: 26-knative/target/cold-start/<time>/results.md
#   26-knative/scripts/cold-start.sh [N]        (default N=5; ~20-30 min; after deploy-local.sh)
set -euo pipefail
cd "$(dirname "$0")/.."   # 26-knative
source scripts/lib.sh
N="${1:-5}"
OUT="target/cold-start/$(date +%Y%m%d-%H%M%S)"
mkdir -p "$OUT"
CATALOGS="catalog-jvm catalog-aot catalog-aot-spring catalog-native"

echo "==> images onto every node"
images=$(k get "$KSVC" -o jsonpath='{range .items[*]}{.spec.template.spec.containers[0].image}{"\n"}{end}' | grep -v '^dev.local/' | sort -u)
for node in $(kind get nodes --name "$CLUSTER"); do
    for image in $images; do docker exec "$node" crictl pull "$image" >/dev/null; done
done
ok "pulled: $(echo "$images" | tr '\n' ' ')"

# median and range of a column of numbers
stats() { sort -n | awk '{ v[NR] = $1 } END { m = (NR % 2) ? v[(NR + 1) / 2] : (v[NR / 2] + v[NR / 2 + 1]) / 2;
    printf "%.2f | %.2f–%.2f", m, v[1], v[NR] }'; }

for s in $CATALOGS; do
    : > "$OUT/$s.txt"
    for i in $(seq 1 "$N"); do
        wait_zero "$s" 300
        read -r status t <<<"$(timed_get "$s.$DOMAIN" /api/categories)"
        [ "$status" = 200 ] || fail "$s run $i: $status"
        echo "$t" >> "$OUT/$s.txt"
        echo "      $s run $i: $t s"
    done
done

# The function is cluster-local: timed from a pod inside the cluster, straight to the service (the Broker would add
# its own hops and retries to the number)
: > "$OUT/forge-inspector.txt"
for i in $(seq 1 "$N"); do
    wait_zero forge-inspector 300
    k delete pod cold-fn --ignore-not-found --wait=true >/dev/null
    k run cold-fn --restart=Never --quiet --image=curlimages/curl:8.11.1 -- -s -o /dev/null -m 60 \
        -w '%{http_code} %{time_total}' -X POST "http://forge-inspector.$NS.svc.cluster.local/" \
        -H 'ce-specversion: 1.0' -H "ce-id: cold-$i" -H 'ce-source: /cold-start' \
        -H 'ce-type: de.ibikus.hephaestus.forge.maintenance' >/dev/null
    k wait --for=jsonpath='{.status.phase}'=Succeeded pod/cold-fn --timeout=120s >/dev/null || fail "function run $i"
    read -r status t <<<"$(k logs cold-fn)"
    [ "$status" = 202 ] || fail "forge-inspector run $i: $status"
    echo "$t" >> "$OUT/forge-inspector.txt"
    echo "      forge-inspector run $i: $t s"
done
k delete pod cold-fn --ignore-not-found --wait=false >/dev/null

{
    echo "# Cold start from zero — $(date '+%Y-%m-%d %H:%M'), n=$N, images on the nodes"
    echo
    echo "| Service | Median, s | Range, s |"
    echo "|---|---|---|"
    for s in $CATALOGS forge-inspector; do
        echo "| $s | $(stats < "$OUT/$s.txt" | sed 's/ | / | /') |"
    done
    echo
    echo "From the first byte of the request to the answer: Knative's activator holds the request while a pod starts."
    echo "Catalogs: GET /api/categories through the platform Gateway (Spring Boot, Flyway, PostgreSQL)."
    echo "forge-inspector: POST of one CloudEvent from a pod in the cluster (plain Java 25, no framework)."
} > "$OUT/results.md"
cat "$OUT/results.md"
