#!/usr/bin/env bash
# May Inventory be released now? The error budget policy (docs/error-budget-policy.md) as an exit code: 0 yes, 1 no.
#   scripts/budget-gate.sh [feature|fix]      feature is the default; a fix with an empty budget needs REASON
# BUDGET overrides the value from Prometheus (share that remains, 1 = untouched; used by the test).
set -euo pipefail
cd "$(dirname "$0")/.."   # 20-progressive-delivery
source scripts/lib.sh
KIND="${1:-feature}"
case "$KIND" in feature|fix) ;; *) echo "usage: scripts/budget-gate.sh [feature|fix]" >&2; exit 2 ;; esac
BUDGET="${BUDGET-$(prom 'slo:period_error_budget_remaining:ratio{sloth_service="inventory"}' 2>/dev/null || true)}"

# share of the budget in percent, or nothing when it is no number
percent=$(python3 -c '
import math, sys
try:
    value = float(sys.argv[1])
except ValueError:
    sys.exit()
if math.isfinite(value):
    print(math.floor(100 * value))' "$BUDGET" | tr -d '\r')

if [ -z "$percent" ]; then
    echo "NO    the error budget is unknown (no data in Prometheus): find out first"
    exit 1
elif [ "$percent" -gt 25 ]; then
    echo "YES   $percent % of the error budget left"
elif [ "$percent" -gt 0 ]; then
    echo "YES   only $percent % of the error budget left: one change at a time"
elif [ "$KIND" = fix ] && [ -n "${REASON:-}" ]; then
    echo "YES   the error budget is spent ($percent %), released as a fix: $REASON"
elif [ "$KIND" = fix ]; then
    echo "NO    the error budget is spent ($percent %): say why this fix goes out (REASON=...)"
    exit 1
else
    echo "NO    the error budget is spent ($percent %): only fixes of reliability and security go out"
    exit 1
fi
