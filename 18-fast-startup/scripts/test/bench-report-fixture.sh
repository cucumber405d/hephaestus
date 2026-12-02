#!/usr/bin/env bash
# bench_report.py on committed raw data (5 cold starts of jvm, native at 128 MiB with one OOM-killed start):
# medians, ranges and the OOM cell exactly as expected — no Docker needed.
set -euo pipefail

SCRIPTS="$(cd "$(dirname "$0")/.." && pwd)"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
cp "$SCRIPTS"/test/bench-fixture/{raw,warmup,images,build-times}.csv "$TMP/"
python3 "$SCRIPTS/bench_report.py" "$TMP" > /dev/null
if diff <(tr -d '\r' < "$TMP/results.md") <(tr -d '\r' < "$SCRIPTS/test/bench-fixture/expected.md"); then
    echo "bench report fixture OK"
else
    echo "FAIL  bench report differs from expected.md" >&2
    exit 1
fi
