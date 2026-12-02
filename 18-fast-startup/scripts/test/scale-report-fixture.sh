#!/usr/bin/env bash
# scale_report.py on a committed "kubectl get pods -o json" excerpt: only the pods created by the scale-out, seconds
# from creation to Ready, a pod that never got Ready listed last — no cluster needed.
set -euo pipefail

SCRIPTS="$(cd "$(dirname "$0")/.." && pwd)"
if diff <(python3 "$SCRIPTS/scale_report.py" "$SCRIPTS/test/scale-fixture/pods.json" 2026-12-02T10:05:00Z | tr -d '\r') \
    <(tr -d '\r' < "$SCRIPTS/test/scale-fixture/expected.txt"); then
    echo "scale report fixture OK"
else
    echo "FAIL  scale report differs from expected.txt" >&2
    exit 1
fi
