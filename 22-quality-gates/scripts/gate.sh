#!/usr/bin/env bash
# Gate of 22 (plan task 1) on 02-rest-service: without -Pquality the build is unchanged (no Error Prone in the
# effective POM); with -Pquality Error Prone runs on JDK 25 (no startup error) and PIT runs the JUnit 6 tests (a
# report with mutations, at least one killed). Logs in 22-quality-gates/target/gate/.
#   22-quality-gates/scripts/gate.sh
set -euo pipefail
cd "$(dirname "$0")/../.."   # repository root
out=22-quality-gates/target/gate; mkdir -p "$out"
ok() { echo "ok    $*"; }
fail() { echo "FAIL  $*" >&2; exit 1; }

./mvnw -B -ntp -q -f 02-rest-service/catalog/pom.xml help:effective-pom -Doutput="$PWD/$out/effective-default.xml" >/dev/null
! grep -q 'Xplugin:ErrorProne' "$out/effective-default.xml" || fail "Error Prone in the default build"
./mvnw -B -ntp -q -f 02-rest-service/catalog/pom.xml help:effective-pom -Pquality -Doutput="$PWD/$out/effective-quality.xml" >/dev/null
grep -q 'Xplugin:ErrorProne' "$out/effective-quality.xml" || fail "no Error Prone with -Pquality"
grep -q 'mapstruct-processor' "$out/effective-quality.xml" || fail "-Pquality lost the MapStruct processor"
ok "default build without Error Prone; -Pquality adds it and keeps MapStruct"

./mvnw -B -ntp -f 02-rest-service/pom.xml verify -Pquality > "$out/quality.log" 2>&1 \
    || { tail -40 "$out/quality.log" >&2; fail "02 with -Pquality (strict since task 3) failed: $out/quality.log"; }
# a crash of the plugin or javac internals not exported - not the word "exception" (bugpattern links such as
# errorprone.info/bugpattern/UnusedException are ordinary findings)
crash='IllegalAccessError|An unhandled exception was thrown by the Error Prone'
grep -qE "$crash" "$out/quality.log" \
    && { grep -E "$crash" "$out/quality.log" | head -5 >&2; fail "Error Prone did not start cleanly"; }
ok "02 compiles with Error Prone + NullAway (strict): $(grep -cE '\] \[[A-Z][A-Za-z0-9]+\] ' "$out/quality.log" || true) finding(s)"

report=02-rest-service/catalog/target/pit-reports/mutations.xml
[ -s "$report" ] || fail "no PIT report ($report)"
python3 - "$report" <<'PY'
import sys, xml.etree.ElementTree as ET
m = ET.parse(sys.argv[1]).getroot().findall("mutation")
killed = sum(1 for x in m if x.get("status") == "KILLED")
print(f"ok    PIT ran the JUnit 6 tests: {len(m)} mutations, {killed} killed ({100 * killed // max(len(m), 1)}%)")
sys.exit(0 if m and killed else 1)
PY
echo "GATE OK"
