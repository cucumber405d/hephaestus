#!/usr/bin/env bash
# Fixture test of scan.py: one planted finding per class, clean files stay clean (no git, no Maven).
#   docs/review/scripts/test/scan-fixture.sh
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
actual="$(cd "$here/fixtures" && python3 "$here/../scan.py" --root . --no-git all | grep -v '^scanned ')"
if diff <(echo "$actual") "$here/expected.txt"; then
    echo "ok    scan.py finds every planted finding and nothing else"
else
    echo "FAIL  scan.py output differs from expected.txt" >&2; exit 1
fi
