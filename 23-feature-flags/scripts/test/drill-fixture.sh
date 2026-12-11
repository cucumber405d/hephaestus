#!/usr/bin/env bash
# drill_report.py against four recorded k6 summaries: the table must match test/drill-fixture/expected.md, with a
# run without unexpected answers (no "unexpected" metric at all) shown as 0.
set -euo pipefail
cd "$(dirname "$0")/../.."   # 23-feature-flags
actual=$(python3 scripts/drill_report.py test/drill-fixture | tr -d '\r')
if [ "$actual" != "$(tr -d '\r' < test/drill-fixture/expected.md)" ]; then
    diff <(echo "$actual") <(tr -d '\r' < test/drill-fixture/expected.md) || true
    echo "FAIL drill_report.py output differs from expected.md"
    exit 1
fi
echo "FIXTURE OK"
