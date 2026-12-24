#!/usr/bin/env bash
# The 31 stack in Docker Compose, fresh and ready: images (unless SKIP_BUILD=true), down -v, up --wait, the handbook loaded.
#   31-ai-advisor/scripts/stack-up.sh [stub|ollama]      (default stub)
# stub: canned answers from stub/scenarios.json. ollama: the real model of Ollama on this computer; the models have to be
# there (ollama pull), ADVISOR_CHAT_MODEL and ADVISOR_EMBEDDING_MODEL choose them.
# Stop it: docker compose -p hephaestus-31 down -v. Needs JDK 25, Docker, curl, python3.
set -euo pipefail
cd "$(dirname "$0")/.."   # 31-ai-advisor
# shellcheck source=lib.sh
. scripts/lib.sh
case "${1:-stub}" in
    stub) services=() ;;
    ollama)
        export OLLAMA_URL="${OLLAMA_URL:-http://host.docker.internal:11434}"
        services=(postgres workshop advisor) ;;
    *) echo "usage: $0 [stub|ollama]" >&2; exit 2 ;;
esac
mkdir -p target

if [ "${SKIP_BUILD:-false}" != "true" ]; then
    echo "==> build (images)"
    # The base image comes through the Docker daemon (its login, its mirror), as in 30
    base=$(sed -n 's/.*<jre.image>\(.*\)<.*/\1/p' pom.xml)
    docker image inspect "$base" > /dev/null 2>&1 || docker pull -q "$base" > /dev/null
    ../mvnw -B -ntp -f pom.xml package jib:dockerBuild -DskipTests -Dspotless.check.skip=true \
        "-Djib.from.image=docker://$base" > target/build.log 2>&1 \
        || { tail -40 target/build.log >&2; echo "FAIL  build" >&2; exit 1; }
fi

echo "==> stack (${1:-stub})"
compose down -v > /dev/null 2>&1 || true
compose up -d --wait "${services[@]}" > target/compose.log 2>&1 || { tail -30 target/compose.log >&2; fail "compose up"; }
wait_code 200 90 "$WORKSHOP/actuator/health/readiness" || fail "workshop is not ready"
wait_code 200 90 "$ADVISOR/actuator/health/readiness" || fail "advisor is not ready"
wait_code 200 120 "$ADVISOR/api/handbook/search?q=Schwert" || fail "the handbook is not loaded"
ok "stack is up: advisor $ADVISOR, workshop $WORKSHOP"
