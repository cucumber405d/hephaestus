#!/usr/bin/env bash
# Builds the start variants of the catalog as images hephaestus/fs-catalog:<variant>.
#   scripts/build-images.sh [jvm|aot|aot-spring|native|aot-trained ...|all]  (default: jvm aot aot-spring native;
#                                                                             all: the four plus aot-trained)
# The jars are built on the host (Maven, the same commit for every variant); images by docker/*.Dockerfile.
# An AOT cache is trained in a container of the variant's base image against the PostgreSQL of the Compose stack:
#   aot, aot-spring:  start only (-Dspring.context.exit=onRefresh: exit once the context is refreshed)
#   aot-trained:      start plus 30 s of load (JEP 515 method profiles need traffic), then a normal stop
# and checked with -XX:AOTMode=on, which refuses to start when the cache cannot be used (other JDK or classpath).
# Build seconds per variant: target/build-times.csv. Needs JDK 25 and Docker.
set -Eeuo pipefail

cd "$(dirname "$0")/.."   # 18-fast-startup
source scripts/lib.sh
trap 'echo "FAIL  line $LINENO: $BASH_COMMAND" >&2' ERR
VARIANTS="${*:-$VARIANTS_ALL}"
[ "$VARIANTS" = all ] && VARIANTS="$VARIANTS_ALL aot-trained"
mkdir -p target/jars target/aot
[ -f target/build-times.csv ] || echo "variant,seconds" > target/build-times.csv

# build_jar <maven profile or -> <name>: a clean build each time (process-aot output must not leak between variants)
build_jar() {
    local profile=() log="target/jars/$2.log"
    [ "$1" = "-" ] || profile=(-P"$1")
    ../mvnw -B -ntp -f pom.xml -pl catalog clean package "${profile[@]}" -DskipTests -Dspotless.check.skip=true \
        > "$log" 2>&1 || { tail -30 "$log"; exit 1; }
    cp catalog/target/fs-catalog-0.1.0-SNAPSHOT.jar "target/jars/$2.jar"
}
# base <image> <jar> [java options]: the extracted jar on a JRE
base() {
    dock build -q -f docker/jvm.Dockerfile --build-arg JAR="$2" --build-arg JAVA_OPTS="${3:-}" -t "$1" target/jars \
        > /dev/null
}
# train <base image> <mode: start|load> <output dir>: records app.aot in a container of the base image
train() {
    # 2 GiB: at exit the training JVM launches a second JVM that assembles the cache, both inside this container
    # (with 512 MiB and G1 the container is OOM-killed while assembling, silently); the measured containers keep
    # their limits — the heap size may differ between training and run, the GC may not
    local name=fs-training opts=(-XX:AOTCacheOutput=/tmp/app.aot) MEMORY=2g
    dock rm -f "$name" > /dev/null 2>&1 || true
    fresh_db
    if [ "$2" = start ]; then
        # shellcheck disable=SC2046
        dock run --name "$name" $(run_opts) -e JAVA_TOOL_OPTIONS="$(java_opts "$1") ${opts[*]} -Dspring.context.exit=onRefresh" \
            "$1" > "$3/training.log" 2>&1 || {
            grep -v 'warning\]\[aot\]' "$3/training.log" | tail -20
            echo "training of $1 failed: $(dock inspect -f 'exit {{.State.ExitCode}}, OOMKilled {{.State.OOMKilled}}' "$name")" >&2
            exit 1
        }
    else
        # shellcheck disable=SC2046
        dock run -d --name "$name" $(run_opts) -e JAVA_TOOL_OPTIONS="$(java_opts "$1") ${opts[*]}" "$1" > /dev/null
        for _ in $(seq 1 120); do
            dock run --rm --network "$NETWORK" curlimages/curl -sf "http://$name:8080/actuator/health/readiness" \
                > /dev/null 2>&1 && break
            sleep 1
        done
        # A wait that runs out must fail, not go on as if ready (global review, item 19)
        dock run --rm --network "$NETWORK" curlimages/curl -sf "http://$name:8080/actuator/health/readiness" \
            > /dev/null 2>&1 || { echo "FAIL $name not ready after 120 s: no training run" >&2; exit 1; }
        load "$name" -e DURATION=30s > "$3/training-load.log" 2>&1
        # a normal stop: the JVM writes the cache on exit
        dock stop -t 60 "$name" > /dev/null
        dock logs "$name" > "$3/training.log" 2>&1
    fi
    dock cp "$name:/tmp/app.aot" "$3/app.aot"
    dock rm -f "$name" > /dev/null
    compose down -v > /dev/null 2>&1
}
# the JAVA_TOOL_OPTIONS baked into an image
java_opts() { dock image inspect -f '{{range .Config.Env}}{{println .}}{{end}}' "$1" | sed -n 's/^JAVA_TOOL_OPTIONS=//p' | tr -d '\r'; }
# with_cache <variant> <base image> <mode> [java options]: trained cache layered on the base, then verified
with_cache() {
    local dir="target/aot/$1"
    rm -rf "$dir" && mkdir -p "$dir"
    train "$2" "$3" "$dir"
    dock build -q -f docker/aot.Dockerfile --build-arg BASE="$2" --build-arg JAVA_OPTS="${4:-}" \
        -t "hephaestus/fs-catalog:$1" "$dir" > /dev/null
    # AOTMode=on: the JVM refuses to start if it cannot map the cache; onRefresh: exit after the context is up
    fresh_db
    # shellcheck disable=SC2046
    dock run --rm $(run_opts) \
        -e JAVA_TOOL_OPTIONS="$(java_opts "hephaestus/fs-catalog:$1") -XX:AOTMode=on -Xlog:aot -Dspring.context.exit=onRefresh" \
        "hephaestus/fs-catalog:$1" > "$dir/verify.log" 2>&1 \
        || { tail -30 "$dir/verify.log"; echo "AOT cache of $1 not usable" >&2; exit 1; }
    compose down -v > /dev/null 2>&1
    echo "ok    $1: AOT cache $(du -h "$dir/app.aot" | cut -f1) used (AOTMode=on)"
}

for variant in $VARIANTS; do
    start=$SECONDS
    case "$variant" in
        jvm)
            build_jar - jvm
            base hephaestus/fs-catalog:jvm jvm.jar
            ;;
        aot)
            build_jar - jvm
            base hephaestus/fs-catalog:aot-base jvm.jar
            with_cache aot hephaestus/fs-catalog:aot-base start
            ;;
        aot-trained)
            build_jar - jvm
            base hephaestus/fs-catalog:aot-base jvm.jar
            with_cache aot-trained hephaestus/fs-catalog:aot-base load
            ;;
        aot-spring)
            build_jar spring-aot spring-aot
            base hephaestus/fs-catalog:aot-spring-base spring-aot.jar -Dspring.aot.enabled=true
            with_cache aot-spring hephaestus/fs-catalog:aot-spring-base start -Dspring.aot.enabled=true
            ;;
        native)
            build_jar native native
            dock build -f docker/native.Dockerfile -t hephaestus/fs-catalog:native target/jars \
                > target/jars/native-image.log 2>&1 || { tail -40 target/jars/native-image.log; exit 1; }
            ;;
        *) echo "unknown variant $variant" >&2 && exit 64 ;;
    esac
    echo "$variant,$((SECONDS - start))" >> target/build-times.csv
    echo "ok    $variant built in $((SECONDS - start)) s ($(dock image inspect -f '{{.Size}}' "hephaestus/fs-catalog:$variant" | awk '{printf "%.0f MiB", $1/1048576}'))"
done
echo "IMAGES OK"
