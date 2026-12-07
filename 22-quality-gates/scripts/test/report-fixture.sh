#!/usr/bin/env bash
# Fixture test of report.py: sample Maven logs -> the expected Markdown table (no Maven needed).
#   22-quality-gates/scripts/test/report-fixture.sh
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
actual="$(python3 "$here/../report.py" "$here/report-fixture/logs")"
if diff <(echo "$actual") "$here/report-fixture/expected.md"; then
    echo "ok    report.py renders the fixture logs"
else
    echo "FAIL  report.py output differs from report-fixture/expected.md" >&2
    exit 1
fi
