#!/usr/bin/env bash
# The Gherkin e2e of one subproject against its running environment (started by the subproject's own scripts).
#   28-bdd-e2e/scripts/run.sh <subproject> [-DbaseUrl=... -DcomposeFile=... -Dnamespace=...]
# Report: 28-bdd-e2e/target/cucumber/report.html
set -euo pipefail
[ $# -ge 1 ] || { echo "usage: $0 <subproject> [maven args]" >&2; exit 2; }
subproject="$1"; shift
cd "$(dirname "$0")/../.."
./mvnw -B -ntp -f 28-bdd-e2e/pom.xml verify -Pbdd -Dsubproject="$subproject" "$@"
