#!/usr/bin/env bash
# The 24 drill: every experiment one after another (each on fresh pods, see scripts/chaos.sh), its output kept, its
# outcome and RESULT line collected into raw.txt, the table into results.md. A failing experiment does not stop the
# drill: its row says FAILED with the reason.
#   24-chaos-engineering/scripts/drills.sh        (after scripts/deploy-local.sh; ~25-35 min)
# Writes target/drills/<time>/{raw.txt,results.md,<ID>.log}. Needs kubectl, python3.
set -euo pipefail
cd "$(dirname "$0")/.."   # 24-chaos-engineering
OUT="target/drills/$(date +%Y-%m-%d_%H-%M-%S)"
mkdir -p "$OUT"
: > "$OUT/raw.txt"

for id in E1 E2 E3 E4 E5 E6 E7 W; do
    echo "==> $id"
    if scripts/chaos.sh "$id" > "$OUT/$id.log" 2>&1; then
        echo "$id OK" >> "$OUT/raw.txt"
    elif grep -q "unsupported on this cluster" "$OUT/$id.log"; then
        echo "$id UNSUPPORTED $(grep -m1 'unsupported on this cluster' "$OUT/$id.log" | sed 's/^FAIL *//')" >> "$OUT/raw.txt"
    else
        echo "$id FAIL $(grep -m1 '^FAIL' "$OUT/$id.log" | sed 's/^FAIL *//')" >> "$OUT/raw.txt"
    fi
    grep '^RESULT ' "$OUT/$id.log" >> "$OUT/raw.txt" || true
    tail -1 "$OUT/raw.txt" | cut -c1-160
done

python3 scripts/drill_report.py "$OUT/raw.txt" | tr -d '\r' > "$OUT/results.md"
cat "$OUT/results.md"
echo "DRILL DONE: $OUT/results.md"
