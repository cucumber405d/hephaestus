#!/usr/bin/env bash
# Licences of everything a Maven subproject ships (scopes compile, provided, runtime; not test) against the allow list
# of ADR-0048: the CycloneDX plugin, whose version Spring Boot's parent POM manages, writes an SBOM per subproject from
# the POMs (nothing is compiled), licence_check.py reads them.
#   22-quality-gates/licences/licences.sh                      every subproject with a pom.xml
#   22-quality-gates/licences/licences.sh 02-rest-service ...  only these
# Needs JDK 25 and python3. MVN=mvn uses an installed Maven instead of the wrapper.
set -euo pipefail

cd "$(dirname "$0")/../.."   # repository root
export PYTHONUTF8=1
MVN="${MVN:-./mvnw}"
GOAL=org.cyclonedx:cyclonedx-maven-plugin:makeAggregateBom

options=()
if [ $# -eq 0 ]; then
    options=(--complete)
    for pom in [0-9][0-9]-*/pom.xml; do set -- "$@" "${pom%/pom.xml}"; done
fi

sboms=()
log=$(mktemp)
trap 'rm -f "$log"' EXIT
for subproject in "$@"; do
    subproject=${subproject%/}
    [ -f "$subproject/pom.xml" ] || { echo "FAIL  $subproject has no pom.xml" >&2; exit 1; }
    started=$(date +%s)
    sbom="$subproject/target/licences.cdx.json"
    rm -f "$sbom"   # never check the SBOM of an earlier run
    "$MVN" -B -ntp -f "$subproject/pom.xml" "$GOAL" -DoutputFormat=json -DoutputName=licences.cdx > "$log" 2>&1 \
        || { cat "$log" >&2; echo "FAIL  $subproject: no SBOM" >&2; exit 1; }
    echo "sbom  $subproject ($(($(date +%s) - started)) s)"
    sboms+=("$sbom")
done

python3 22-quality-gates/licences/licence_check.py ${options[@]+"${options[@]}"} "${sboms[@]}"
