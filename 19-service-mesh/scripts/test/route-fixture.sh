#!/usr/bin/env bash
# Self-test of scripts/route.sh: the rendered route for known inputs, and refused inputs.
set -euo pipefail
cd "$(dirname "$0")/../.."   # 19-service-mesh
fail() { echo "FAIL  $*" >&2; exit 1; }

diff -u scripts/test/route/plain-90-10.yaml <(scripts/route.sh 90 10 plain --dry-run) || fail "plain 90/10"
diff -u scripts/test/route/resilient-100-0.yaml <(scripts/route.sh 100 0 resilient --dry-run) || fail "resilient 100/0"
diff -u k8s/mesh/route/inventory.yaml <(scripts/route.sh 100 0 --dry-run) || fail "k8s/mesh/route/inventory.yaml is not 100 0 plain"
grep -q 'codes: \[503\]' scripts/test/route/resilient-100-0.yaml || fail "resilient must retry 503 only"
grep -q 'attempts: 2' scripts/test/route/resilient-100-0.yaml || fail "2 retries = 3 attempts, as Resilience4j"

if out=$(scripts/route.sh 90 20 --dry-run 2>&1); then fail "90 + 20 accepted"; fi
echo "$out" | grep -q "weights must add up to 100" || fail "90 + 20: $out"
if scripts/route.sh 100 0 fast --dry-run >/dev/null 2>&1; then fail "unknown mode accepted"; fi
if scripts/route.sh 1x 99 --dry-run >/dev/null 2>&1; then fail "non-number accepted"; fi
echo "route fixture OK"
