#!/usr/bin/env bash
# check-flags.py against the real flag file and one broken file per rule: the real one passes, each broken one fails.
set -euo pipefail
cd "$(dirname "$0")/../.."   # 23-feature-flags
python3 scripts/check-flags.py flags/flags.json > /dev/null || { echo "FAIL flags/flags.json rejected"; exit 1; }
echo "ok    flags/flags.json"
for f in test/flags/bad-*.json; do
    if python3 scripts/check-flags.py "$f" > /dev/null 2>&1; then
        echo "FAIL $f accepted"
        exit 1
    fi
    echo "ok    $f rejected"
done
echo "FIXTURE OK"
