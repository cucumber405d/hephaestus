#!/usr/bin/env bash
# Fixture test of sonar_gate.py: a green project_status passes (exit 0), a red one fails (exit 1) and names every
# failed condition with its value and threshold; a missing status is an error, never a pass (no SonarQube needed).
#   22-quality-gates/scripts/test/sonar-fixture.sh
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; gate="$here/../sonar_gate.py"; fx="$here/sonar-fixture"
fail() { echo "FAIL  $*" >&2; exit 1; }
out=$(python3 "$gate" < "$fx/ok.json"); rc=$?
[ $rc -eq 0 ] && grep -q "quality gate OK" <<<"$out" || fail "green status: rc=$rc, output: $out"
out=$(python3 "$gate" < "$fx/error.json" 2>&1); rc=$?
[ $rc -eq 1 ] || fail "red status must exit 1, got $rc"
grep -q "coverage = 91.2 (fails when LT 99)" <<<"$out" || fail "coverage condition not named: $out"
grep -q "security_rating = 3 (fails when GT 1)" <<<"$out" || fail "security condition not named: $out"
! grep -q "reliability_rating" <<<"$out" || fail "a passed condition is reported as failed: $out"
out=$(echo '{}' | python3 "$gate" 2>&1); rc=$?
[ $rc -ne 0 ] || fail "a status without projectStatus must not pass"
echo "ok    sonar_gate.py: OK passes, ERROR fails with its conditions, garbage fails"
