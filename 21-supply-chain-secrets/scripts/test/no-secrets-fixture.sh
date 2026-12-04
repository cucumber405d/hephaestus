#!/usr/bin/env bash
# Self-test of scripts/test/no-secrets-in-output.sh with secret values given through SECRET_VALUES (newline-separated)
# instead of the cluster: a planted value is found, a clean file passes, short values are not matched.
set -euo pipefail
cd "$(dirname "$0")"   # scripts/test
fail() { echo "FAIL  $*" >&2; exit 1; }
export SECRET_VALUES=$'Zq8xK2pLw9\nshort'
./no-secrets-in-output.sh no-secrets/clean.txt >/dev/null || fail "clean file reported"
if ./no-secrets-in-output.sh no-secrets/clean.txt no-secrets/leaky.txt >/dev/null 2>&1; then fail "leak not found"; fi
report=$(./no-secrets-in-output.sh no-secrets/leaky.txt 2>&1 || true)
grep -q 'leaky.txt: line(s) 2' <<< "$report" || fail "the report names the file and line: $report"
if grep -q 'Zq8xK2pLw9' <<< "$report"; then fail "the report prints the secret"; fi
echo "no-secrets fixture OK"
