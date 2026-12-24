#!/usr/bin/env bash
# The 30 stack in Docker Compose, fresh and ready: images (unless SKIP_BUILD=true), down -v, up --wait, the services
# ready, the Debezium connector registered.
#   30-polyglot-persistence/scripts/stack-up.sh [cards|basket|search|all]      (default all)
# Stop it: docker compose -p hephaestus-30 down -v. Needs JDK 25, Docker, curl, python3.
set -euo pipefail
cd "$(dirname "$0")/.."   # 30-polyglot-persistence
# shellcheck source=lib.sh
. scripts/lib.sh
PROFILE="${1:-all}"
case "$PROFILE" in
    cards) urls=("$CATALOG" "$CATALOG_MONGO") ;;
    basket) urls=("$BASKET") ;;
    search) urls=("$CATALOG" "$SEARCH") ;;
    all) urls=("$CATALOG" "$CATALOG_MONGO" "$BASKET" "$SEARCH") ;;
    *) echo "usage: $0 [cards|basket|search|all]" >&2; exit 2 ;;
esac
mkdir -p target

if [ "${SKIP_BUILD:-false}" != "true" ]; then
    echo "==> build (images)"
    # The base image comes through the Docker daemon (its login, its mirror): Jib on its own asks Docker Hub with the
    # login of config.json, and an expired one stops the build although "docker pull" works
    base=$(sed -n 's/.*<jre.image>\(.*\)<.*/\1/p' pom.xml)
    docker image inspect "$base" > /dev/null 2>&1 || docker pull -q "$base" > /dev/null
    ../mvnw -B -ntp -f pom.xml package jib:dockerBuild -DskipTests -Dspotless.check.skip=true \
        "-Djib.from.image=docker://$base" > target/build.log 2>&1 \
        || { tail -40 target/build.log >&2; echo "FAIL  build" >&2; exit 1; }
fi

echo "==> stack (profile $PROFILE)"
compose down -v > /dev/null 2>&1 || true
MSYS_NO_PATHCONV=1 docker compose -f compose.yaml -p "$PROJECT" --profile "$PROFILE" up -d --wait > target/compose.log 2>&1 \
    || { tail -30 target/compose.log >&2; fail "compose up"; }
for url in "${urls[@]}"; do
    wait_ready "$url" 120 || fail "$url not ready"
done
ok "${#urls[@]} service(s) ready"

if [ "$PROFILE" = search ] || [ "$PROFILE" = all ]; then
    echo "==> connector"
    scripts/register-connector.sh > target/connector.log 2>&1 || { cat target/connector.log >&2; fail "connector"; }
    ok "Debezium reads the catalog's table"
fi
