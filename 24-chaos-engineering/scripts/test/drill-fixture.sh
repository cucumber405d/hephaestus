#!/usr/bin/env bash
# drill_report.py against a recorded raw.txt: the table must match test/drill-fixture/expected.md (a failed, an
# unsupported and a missing number included).
set -euo pipefail
cd "$(dirname "$0")/../.."   # 24-chaos-engineering
actual=$(python3 scripts/drill_report.py test/drill-fixture/raw.txt | tr -d '\r')
if [ "$actual" != "$(tr -d '\r' < test/drill-fixture/expected.md)" ]; then
    diff <(echo "$actual") <(tr -d '\r' < test/drill-fixture/expected.md) || true
    echo "FAIL drill_report.py output differs from expected.md"
    exit 1
fi
echo "FIXTURE OK"
