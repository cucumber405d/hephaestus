#!/usr/bin/env bash
# What a stranger gets from the published contracts: a POM which stands alone and a JAR with classes, schemas and the
# .proto file. Publishes into a temporary folder. Needs JDK 25.
set -euo pipefail
cd "$(dirname "$0")/../../.."   # repository root
fail() { echo "FAIL  $*" >&2; exit 1; }
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
# Maven on Windows wants C:/... in a file URL; cygpath is there in Git Bash
URL="file://$TMP"; ! command -v cygpath >/dev/null || URL="file:///$(cygpath -m "$TMP")"
./mvnw -B -q -ntp -f 14-contracts-grpc/pom.xml -pl contracts deploy -DskipTests -DskipITs -Djacoco.skip=true \
    -DaltDeploymentRepository="github::$URL"
POM=$(find "$TMP" -name '*.pom'); JAR=$(find "$TMP" -name '*[0-9].jar')
[ -n "$POM" ] && [ -n "$JAR" ] || fail "nothing was published"
! grep -q "<parent>" "$POM" || fail "the POM needs a parent nobody outside can resolve"
! grep -qE 'SNAPSHOT|\$\{' "$POM" || fail "the POM has a SNAPSHOT or an open property"
! grep -q "<scope>test</scope>" "$POM" || fail "the POM brings test dependencies"
python3 - "$JAR" <<'PY' || fail "the JAR is not complete"
import sys, zipfile
names = zipfile.ZipFile(sys.argv[1]).namelist()
for wanted in ("QuoteServiceGrpc.class", "WorkOrderRequest.class", "quote.proto"):
    if not any(name.endswith(wanted) for name in names):
        sys.exit(f"no {wanted} in the JAR: {names[:20]}")
PY
echo "published contract OK: $(basename "$JAR")"
