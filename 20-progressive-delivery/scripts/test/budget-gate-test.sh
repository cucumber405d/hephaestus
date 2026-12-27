#!/usr/bin/env bash
# Every row of the error budget policy: the answer and the exit code of budget-gate.sh. No cluster.
set -euo pipefail
cd "$(dirname "$0")/../.."   # 20-progressive-delivery
check() {   # check <exit code> <text> <budget> [kind] [reason]
    local out code=0
    out=$(BUDGET="$3" REASON="${5:-}" scripts/budget-gate.sh "${4:-feature}") || code=$?
    if [ "$code" != "$1" ] || ! grep -q -- "$2" <<< "$out"; then
        echo "FAIL  budget '$3' ${4:-feature}: exit $code, $out" >&2; exit 1
    fi
}
check 0 "80 % of the error budget left" 0.8
check 0 "26 %" 0.26
check 0 "one change at a time" 0.25
check 0 "one change at a time" 0.01
check 1 "only fixes" 0
check 1 "only fixes" 0.004
check 1 "only fixes" -3.2
check 1 "say why" -3.2 fix
check 0 "released as a fix: leak" -3.2 fix leak
check 0 "80 %" 0.8 fix
check 1 "unknown" ""
check 1 "unknown" NaN
check 1 "unknown" "" fix leak
echo "budget gate OK"
