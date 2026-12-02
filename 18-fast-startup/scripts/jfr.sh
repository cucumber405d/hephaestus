#!/usr/bin/env bash
# A JFR recording of one start variant under load and its summary (GC pauses, hottest methods, allocations).
#   scripts/jfr.sh <variant>        (images from scripts/build-images.sh; native works too: built with JFR)
# Output: target/jfr/<time>-<variant>/{<variant>.jfr,summary.md}. Open the .jfr in JDK Mission Control for the rest.
set -Eeuo pipefail

cd "$(dirname "$0")/.."   # 18-fast-startup
source scripts/lib.sh
source scripts/recorded.sh
trap 'echo "FAIL  line $LINENO: $BASH_COMMAND" >&2' ERR
VARIANT="${1:?variant}"
OUT="target/jfr/$(date +%Y%m%d-%H%M%S)-$VARIANT"
mkdir -p "$OUT"
opts=native
[ "$VARIANT" = native ] || opts=$(dock image inspect -f '{{range .Config.Env}}{{println .}}{{end}}' \
    "hephaestus/fs-catalog:$VARIANT" | sed -n 's/^JAVA_TOOL_OPTIONS=//p' | tr -d '\r')
result=$(recorded "$VARIANT" "hephaestus/fs-catalog:$VARIANT" 512m "$opts" "$OUT")
[ -s "$OUT/$VARIANT.events.json" ] || { echo "FAIL  no JFR recording for $VARIANT (see $OUT/$VARIANT.log)" >&2; exit 1; }
python3 scripts/jfr_summary.py "$OUT/$VARIANT.events.json" "$VARIANT (req/s, p99 ms, failed %, memory MiB: $result)" | tr -d '\r' \
    > "$OUT/summary.md"
cat "$OUT/summary.md"
echo "JFR OK — $OUT"
