#!/usr/bin/env bash
# Self-test of scripts/drill_report.py: a raw CSV with every kind of row -> the expected markdown table.
set -euo pipefail
cd "$(dirname "$0")/.."   # scripts
diff -u test/drill-fixture/expected.md <(python3 drill_report.py test/drill-fixture/raw.csv | tr -d '\r') \
    || { echo "FAIL  drill report" >&2; exit 1; }
echo "drill fixture OK"
