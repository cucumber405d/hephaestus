#!/usr/bin/env bash
# Monorepo quality report (warn mode): compiles every Maven subproject (main + test sources) with the profile
# "quality" - Error Prone + NullAway report findings and never fail the build, 02's strict settings included - and
# renders target/report/report.md from the logs. No tests, no PIT. A subproject that does not compile is a finding
# of its own (the profile must not break any build). "clean" first: an incremental build skips up-to-date sources and
# with them their findings. 01-modern-java needs JDK 27: set JDK27_HOME, otherwise 01 fails on its enforcer rule.
#   JDK27_HOME=... 22-quality-gates/scripts/report.sh [NN-subproject ...]     # default: all subprojects with a pom.xml
set -uo pipefail
cd "$(dirname "$0")/../.."   # repository root
out=22-quality-gates/target/report; mkdir -p "$out"
# Named subprojects re-run only their own logs (the table covers every log present); no argument = a fresh full run.
if [ $# -gt 0 ]; then
    subprojects=("$@")
else
    rm -f "$out"/*.log
    subprojects=(); for p in [0-9][0-9]-*/pom.xml; do subprojects+=("${p%/pom.xml}"); done
fi
for sp in "${subprojects[@]}"; do
    start=$(date +%s)
    jdk="${JAVA_HOME:-}"; [ "$sp" = 01-modern-java ] && [ -n "${JDK27_HOME:-}" ] && jdk="$JDK27_HOME"
    JAVA_HOME="$jdk" ./mvnw -B -ntp -f "$sp/pom.xml" clean test-compile -Pquality -DskipTests \
        -Dquality.nullaway.level=WARN -Dquality.errorprone.args=-XepAllErrorsAsWarnings > "$out/$sp.log" 2>&1
    echo "$sp: exit $? in $(( $(date +%s) - start ))s"
done
python3 22-quality-gates/scripts/report.py "$out" > "$out/report.md"
cat "$out/report.md"
