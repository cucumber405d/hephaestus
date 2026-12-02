#!/usr/bin/env bash
# Why startup matters in Kubernetes: under steady load a deployment is scaled 1 -> 4 (what HPA or KEDA would decide)
# and we measure how long each new pod needs from creation to Ready, and the errors and p99 the load saw meanwhile.
#   scripts/scale-drill.sh [variant ...]     (default: jvm aot aot-spring native; after scripts/deploy-local.sh)
# The load runs as a k6 pod against the variant's Service (only Ready pods get traffic). Numbers from kind on a laptop
# are noisy: compare variants within one run. Results: target/scale/<time>/results.md.
set -Eeuo pipefail

cd "$(dirname "$0")/.."   # 18-fast-startup
source scripts/lib.sh
trap 'echo "FAIL  line $LINENO: $BASH_COMMAND" >&2' ERR
NAMESPACE=hephaestus-18
VARIANTS="${*:-$VARIANTS_ALL}"
OUT="target/scale/$(date +%Y%m%d-%H%M%S)"
mkdir -p "$OUT"
k() { MSYS_NO_PATHCONV=1 kubectl -n "$NAMESPACE" "$@"; }
{
    echo "| variant | new pods: creation → Ready, s | failed requests | p99 ms | req/s |"
    echo "|---|---|---|---|---|"
} > "$OUT/results.md"

for variant in $VARIANTS; do
    deploy="catalog-$variant"
    echo "==> $variant"
    k scale "deploy/$deploy" --replicas=1 > /dev/null
    k rollout status "deploy/$deploy" --timeout=300s > /dev/null
    k delete pod "k6-$variant" --ignore-not-found > /dev/null
    # 90 s of load; the scale-out comes 20 s in
    k run "k6-$variant" -i --restart=Never --image="$LOAD_IMAGE" --env="BASE=http://$deploy" --env=DURATION=90s \
        --env=SUMMARY_STDOUT=1 -- run --quiet - < scripts/load.js > "$OUT/$variant.k6.log" 2>&1 &
    load=$!
    sleep 20
    scaled_at=$(date -u +%Y-%m-%dT%H:%M:%SZ)
    k scale "deploy/$deploy" --replicas=4 > /dev/null
    k rollout status "deploy/$deploy" --timeout=300s > /dev/null || true
    wait "$load" || true
    k get pods -l "app.kubernetes.io/name=$deploy" -o json > "$OUT/$variant.pods.json"
    seconds=$(python3 scripts/scale_report.py "$OUT/$variant.pods.json" "$scaled_at" | tr -d '\r' | awk '{print $2}' \
        | paste -sd ' ' -)
    stats=$(sed -n 's/^SUMMARY //p' "$OUT/$variant.k6.log" | python3 -c 'import json,sys
m=json.loads(sys.stdin.read())
fails=m["http_req_failed"]["values"]["passes"]
print("%d,%.1f,%.0f" % (fails, m["http_req_duration"]["values"]["p(99)"], m["http_reqs"]["values"]["rate"]))' | tr -d '\r')
    echo "| $variant | $seconds | ${stats%%,*} | $(echo "$stats" | cut -d, -f2) | ${stats##*,} |" >> "$OUT/results.md"
    echo "      new pods ready after: $seconds s; failed/p99/rps: $stats"
    k scale "deploy/$deploy" --replicas=1 > /dev/null
    k delete pod "k6-$variant" --ignore-not-found > /dev/null
done
cat "$OUT/results.md"
echo "SCALE OK — $OUT/results.md"
