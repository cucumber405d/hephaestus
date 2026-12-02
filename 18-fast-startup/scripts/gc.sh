#!/usr/bin/env bash
# G1, ZGC (generational) and Serial on the jvm variant under the same load, with JFR pause statistics; plus the
# GC the JVM picks by itself in a 2-CPU/512 MiB container, and whether the AOT cache survives ZGC (JDK 25: it does not).
#   scripts/gc.sh                  (images from scripts/build-images.sh)
# Output: target/gc/<time>/results.md.
set -Eeuo pipefail

cd "$(dirname "$0")/.."   # 18-fast-startup
source scripts/lib.sh
source scripts/recorded.sh
trap 'echo "FAIL  line $LINENO: $BASH_COMMAND" >&2' ERR
OUT="target/gc/$(date +%Y%m%d-%H%M%S)"
mkdir -p "$OUT"
# Heap at half the limit: with 75 % (the images' setting) ZGC and Serial plus JFR did not fit 512 MiB once swap was off
# (OOMKilled; with Docker's default swap they had "survived"). The comparison needs every GC alive at the same heap.
BASE_OPTS="-XX:MaxRAMPercentage=50 -XX:+ExitOnOutOfMemoryError"
AOT_OPTS="$BASE_OPTS -XX:AOTCache=/app/app.aot"

# pauses <label>: "p50 / max / total ms" of the recorded GC pauses
pauses() {
    [ -s "$OUT/$1.events.json" ] || { echo "- (no recording)"; return; }
    python3 scripts/jfr_summary.py "$OUT/$1.events.json" "$1" | tr -d '\r' \
        | sed -n 's/^GC: \([0-9]*\) collections, pause p50 \([0-9.]*\) ms, max \([0-9.]*\) ms, total \([0-9.]*\) ms/\1 \/ \2 \/ \3 \/ \4/p'
}
# aot_usable <JAVA_TOOL_OPTIONS>: yes if the aot image starts with AOTMode=on (refuses an unusable cache)
aot_usable() {
    fresh_db
    # shellcheck disable=SC2046
    if dock run --rm $(run_opts) -e JAVA_TOOL_OPTIONS="$1 -XX:AOTMode=on -Dspring.context.exit=onRefresh" \
        hephaestus/fs-catalog:aot > "$OUT/aot-check.log" 2>&1; then echo yes; else echo no; fi
    compose down -v > /dev/null 2>&1 || true
}

{
    echo "| run | GC in use | AOT cache | req/s | p99 ms | failed % | memory MiB | collections / pause p50 / max / total ms |"
    echo "|---|---|---|---|---|---|---|---|"
} > "$OUT/results.md"
row() { echo "| $1 | $2 | $3 | $(echo "$4" | cut -d, -f1) | $(echo "$4" | cut -d, -f2) | $(echo "$4" | cut -d, -f3) | $(echo "$4" | cut -d, -f4) | $5 |" >> "$OUT/results.md"; }

echo "==> jvm + G1"
r=$(recorded jvm-g1 hephaestus/fs-catalog:jvm 512m "-XX:+UseG1GC $BASE_OPTS" "$OUT")
row "jvm, G1, 512 MiB" G1 - "$r" "$(pauses jvm-g1)"
echo "==> jvm + ZGC"
r=$(recorded jvm-zgc hephaestus/fs-catalog:jvm 512m "-XX:+UseZGC $BASE_OPTS" "$OUT")
row "jvm, ZGC, 512 MiB" "ZGC (generational)" - "$r" "$(pauses jvm-zgc)"
echo "==> jvm + Serial at 256 MiB"
r=$(recorded jvm-serial hephaestus/fs-catalog:jvm 256m "-XX:+UseSerialGC $BASE_OPTS" "$OUT")
row "jvm, Serial, 256 MiB" Serial - "$r" "$(pauses jvm-serial)"
echo "==> jvm, no GC flag (ergonomics)"
r=$(recorded jvm-default hephaestus/fs-catalog:jvm 512m "$BASE_OPTS -Xlog:gc:stdout" "$OUT")
chosen=$(grep -o 'Using [A-Za-z0-9 ]*' "$OUT/jvm-default.log" | head -1 | sed 's/Using //')
row "jvm, no flag, 512 MiB / 2 CPU" "${chosen:-?} (chosen by the JVM)" - "$r" "$(pauses jvm-default)"
echo "==> aot + ZGC"
usable=$(aot_usable "$AOT_OPTS -XX:+UseZGC")
r=$(recorded aot-zgc hephaestus/fs-catalog:aot 512m "$AOT_OPTS -XX:+UseZGC" "$OUT")
row "aot, ZGC, 512 MiB" "ZGC (generational)" "$usable (AOTMode=on)" "$r" "$(pauses aot-zgc)"
echo "==> aot + G1 (reference)"
usable=$(aot_usable "$AOT_OPTS -XX:+UseG1GC")
r=$(recorded aot-g1 hephaestus/fs-catalog:aot 512m "$AOT_OPTS -XX:+UseG1GC" "$OUT")
row "aot, G1, 512 MiB" G1 "$usable (AOTMode=on)" "$r" "$(pauses aot-g1)"
# ZGC did not survive 512 MiB even at half-limit heap: the same pair with room, to compare the collectors themselves
echo "==> jvm + G1 at 1 GiB"
r=$(recorded jvm-g1-1g hephaestus/fs-catalog:jvm 1g "-XX:+UseG1GC $BASE_OPTS" "$OUT")
row "jvm, G1, 1 GiB" G1 - "$r" "$(pauses jvm-g1-1g)"
echo "==> jvm + ZGC at 1 GiB"
r=$(recorded jvm-zgc-1g hephaestus/fs-catalog:jvm 1g "-XX:+UseZGC $BASE_OPTS" "$OUT")
row "jvm, ZGC, 1 GiB" "ZGC (generational)" - "$r" "$(pauses jvm-zgc-1g)"
cat "$OUT/results.md"
echo "GC OK — $OUT/results.md"
