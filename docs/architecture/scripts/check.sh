#!/usr/bin/env bash
# Checks the architecture model docs/architecture/workspace.dsl: Structurizr parses and validates it, then
# model_check.py compares it with the repository (subprojects, containers, topics, paths). Two broken copies of the
# model prove that the comparison can fail.
#   docs/architecture/scripts/check.sh        (needs Docker and python3)
set -euo pipefail
cd "$(dirname "$0")/../../.."   # repository root

# The consolidated image; structurizr/cli and structurizr/lite are end of life (https://docs.structurizr.com/eol)
IMAGE=structurizr/structurizr:2026.09.19-noble
CHECK=docs/architecture/scripts/model_check.py

# host_path <directory>: absolute; Git Bash gives C:/..., which docker -v wants on Windows
host_path() { (cd "$1" && { pwd -W 2> /dev/null || pwd; }); }

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir "$work/out"
chmod 755 "$work"
chmod 777 "$work/out"   # the container writes with its own user

structurizr() {
    MSYS_NO_PATHCONV=1 docker run --rm \
        -v "$(host_path docs/architecture):/usr/local/structurizr:ro" -v "$(host_path "$work/out"):/out" \
        "$IMAGE" "$@"
}

structurizr validate -workspace workspace.dsl
echo "ok    the DSL is valid ($IMAGE)"
structurizr export -workspace workspace.dsl -format json -output /out > "$work/export.log" 2>&1 \
    || { cat "$work/export.log" >&2; exit 1; }
model="$work/out/workspace.json"
[ -s "$model" ] || { echo "FAIL  no JSON export" >&2; cat "$work/export.log" >&2; exit 1; }
python3 "$CHECK" . "$model"

# expect <text> <sed expression>: the model changed by sed must be reported with this text
expect() {
    sed "$2" "$model" > "$work/broken.json"
    if cmp -s "$model" "$work/broken.json"; then echo "FAIL  fixture: '$2' changed nothing" >&2; exit 1; fi
    if out=$(python3 "$CHECK" . "$work/broken.json"); then echo "FAIL  fixture passed: $2" >&2; exit 1; fi
    grep -qF "$1" <<< "$out" || { echo "FAIL  fixture: not reported: $1" >&2; echo "$out" >&2; exit 1; }
}
expect "payment.orders is not in 10-outbox-saga" 's/payment\.commands/payment.orders/g'
expect "no subproject 99" 's/\[09\]/[99]/g'
echo "ok    fixtures: an unknown topic and an unknown subproject are reported"
