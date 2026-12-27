#!/usr/bin/env bash
# "May this version go to production?" answered by a Pact Broker, on a story of three releases:
#   1 Ordering 1.0 and Forge 1.0: verified against each other, both may go, both go
#   2 Ordering 2.0 expects one answer more: NO until the Forge that runs in production has been verified against it
#   3 Forge 2.0 drops a field Ordering reads (scenario 2 of breaking-change.sh; buf lets it pass): NO
# Forge is really built and verified each time (QuotePactBrokerTest publishes the results); only the versions and
# "production" are play. Exit 0 when every answer is the expected one. Needs Docker, JDK 25, the Pact plugin
# (install-pact-plugin.sh), GNU sed (Linux, WSL2). Takes ~6 minutes. KEEP=true leaves the broker running: http://localhost:18086
set -Eeuo pipefail
cd "$(dirname "$0")/.."   # 14-contracts-grpc
PROJECT=hephaestus-14-broker
BROKER=http://localhost:18086
CLI_IMAGE=pactfoundation/pact-cli:1.5.0.1
CONSUMER=ordering
PROVIDER=forge-service-quote
NAME=$(basename "$PWD")
LOGS="$PWD/target/can-i-deploy"
WORK=$(mktemp -d)
rm -rf "$LOGS"; mkdir -p "$LOGS"

ok() { echo "ok    $*"; }
fail() { echo "FAIL  $*" >&2; exit 1; }
compose() { MSYS_NO_PATHCONV=1 docker compose -f compose.broker.yaml -p "$PROJECT" "$@"; }
cleanup() { [ "${KEEP:-false}" = true ] || compose down -v >/dev/null 2>&1 || true; rm -rf "$WORK"; }
trap cleanup EXIT
trap 'echo "FAIL  line $LINENO: $BASH_COMMAND" >&2' ERR

# broker <command>...: the Pact client inside the broker's network; files come in through stdin only (see publish)
broker() {
    MSYS_NO_PATHCONV=1 docker run --rm --network "${PROJECT}_default" -e PACT_BROKER_BASE_URL=http://pact-broker:9292 \
        "$CLI_IMAGE" pact broker "$@"
}
publish() {   # publish <version> <pact file>
    MSYS_NO_PATHCONV=1 docker run --rm -i --network "${PROJECT}_default" -e PACT_BROKER_BASE_URL=http://pact-broker:9292 \
        "$CLI_IMAGE" sh -c "cat > /tmp/pact.json && pact broker publish /tmp/pact.json \
        --consumer-app-version=$1 --branch=main" < "$2" > "$LOGS/publish-$1.log" 2>&1 || { cat "$LOGS/publish-$1.log" >&2; return 1; }
}
deployed() { broker record-deployment --pacticipant="$1" --version="$2" --environment=production >/dev/null; }

# verify <forge version> <root>: builds Forge under <root> and replays the pacts the broker selects; the results go back
verify() {
    (cd "$2" && ./mvnw -B -q -Dspotless.check.skip=true -Djacoco.skip=true -f "$NAME/pom.xml" \
        -pl contracts,supplier-stub,forge-service verify -DskipITs \
        -Dtest=QuotePactBrokerTest -Dsurefire.failIfNoSpecifiedTests=false \
        -Dpactbroker.url="$BROKER" -Dpactbroker.providerBranch=main \
        -Dpact.verifier.publishResults=true -Dpact.provider.version="$1" -Dpact.provider.branch=main) \
        > "$LOGS/verify-$1-$(date +%s).log" 2>&1
}

# answer <yes|no> <participant> <version> <evidence>: asks can-i-deploy and compares both the answer and its reason
answer() {
    local log="$LOGS/$2-$3-$1.log" got=yes
    broker can-i-deploy --pacticipant="$2" --version="$3" --to-environment=production > "$log" 2>&1 || got=no
    sed 's|\x1b\[[0-9;]*m||g' "$log" | grep -E "Computer says|^(There is|The verification|All required)" | sed 's/^/      /' || true
    [ "$got" = "$1" ] || { cat "$log" >&2; fail "$2 $3: expected $1, the broker says $got"; }
    grep -q -- "$4" "$log" || { cat "$log" >&2; fail "$2 $3: $got, but for another reason than '$4'"; }
    ok "can-i-deploy $2 $3 to production: $got"
}

copy() {   # what a build needs, without build output
    mkdir -p "$WORK/$NAME"
    cp ../pom.xml ../mvnw "$WORK/"
    cp -R ../.mvn "$WORK/"
    tar --exclude='./*/target' --exclude='./target' -cf - . | tar -xf - -C "$WORK/$NAME"
}

compose up -d --wait > "$LOGS/up.log" 2>&1 || {
    cat "$LOGS/up.log" >&2; compose logs >&2
    docker inspect -f '{{json .State.Health}}' "$(compose ps -aq pact-broker)" >&2 || true   # what the health check saw
    fail "the broker does not start"
}
ok "Pact Broker at $BROKER"

echo "==> 1. the first release of both"
publish 1.0 pacts/ordering-forge-service-quote.json
answer no "$CONSUMER" 1.0 "no verified pact"
verify 1.0 .. || fail "Forge 1.0 does not honour the committed pact (see $LOGS)"
answer yes "$PROVIDER" 1.0 "Computer says yes"
deployed "$PROVIDER" 1.0
answer yes "$CONSUMER" 1.0 "Computer says yes"
deployed "$CONSUMER" 1.0

echo "==> 2. Ordering 2.0 expects one answer more"
python3 scripts/pact_with_ten.py pacts/ordering-forge-service-quote.json > "$WORK/ordering-2.0.json"
publish 2.0 "$WORK/ordering-2.0.json"
answer no "$CONSUMER" 2.0 "no verified pact"
# In a real pipeline the broker's webhook starts this build for the version of Forge that runs in production
verify 1.0 .. || fail "Forge 1.0 does not honour Ordering 2.0 (see $LOGS)"
answer yes "$CONSUMER" 2.0 "Computer says yes"

echo "==> 3. Forge 2.0 drops lead_time_days"
copy
(cd "$WORK/$NAME" && git apply scripts/scenarios/2-proto-drop-lead-time.patch) || fail "scenario 2 no longer applies"
sed -i '/x-release-please-version/s|<version>[^<]*<|<version>1.3.0-scenario<|' "$WORK/$NAME/contracts/pom.xml"
sed -i '/x-release-please-version/s|<contracts.version>[^<]*<|<contracts.version>1.3.0-scenario<|' \
    "$WORK/$NAME/forge-service/pom.xml"
if verify 2.0 "$WORK"; then fail "Forge 2.0 honours the pacts: the field is still there?"; fi
grep -q lead_time_days "$LOGS"/verify-2.0-*.log || fail "Forge 2.0 failed for another reason (see $LOGS)"
answer no "$PROVIDER" 2.0 "failed"

echo "CAN-I-DEPLOY OK"
