#!/usr/bin/env bash
# check-experiments.py against every experiment of 24 and one broken file per rule: the real ones pass, each broken
# one is rejected.
set -euo pipefail
cd "$(dirname "$0")/../.."   # 24-chaos-engineering
shopt -s nullglob
for f in chaos/*.yaml chaos/capability/*.yaml; do
    [ "$(basename "$f")" = targets.yaml ] && continue
    python3 scripts/check-experiments.py "$f" > /dev/null || { python3 scripts/check-experiments.py "$f"; echo "FAIL $f rejected"; exit 1; }
    echo "ok    $f"
done
for f in test/experiments/bad-*.yaml; do
    if python3 scripts/check-experiments.py "$f" > /dev/null 2>&1; then
        echo "FAIL $f accepted"
        exit 1
    fi
    echo "ok    $f rejected"
done
echo "FIXTURE OK"
