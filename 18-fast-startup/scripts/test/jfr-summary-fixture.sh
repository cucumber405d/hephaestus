#!/usr/bin/env bash
# jfr_summary.py on a committed excerpt of "jfr print --json": GC pause stats, hottest frames and allocation
# weights exactly as expected — no Docker needed.
set -euo pipefail

SCRIPTS="$(cd "$(dirname "$0")/.." && pwd)"
if diff <(python3 "$SCRIPTS/jfr_summary.py" "$SCRIPTS/test/jfr-fixture/events.json" fixture | tr -d '\r') \
    <(tr -d '\r' < "$SCRIPTS/test/jfr-fixture/expected.md"); then
    echo "jfr summary fixture OK"
else
    echo "FAIL  jfr summary differs from expected.md" >&2
    exit 1
fi
