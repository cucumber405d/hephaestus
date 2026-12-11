#!/usr/bin/env bash
# Switches the flags of the running Compose stack: edits the copy in the "flags" volume, flagd picks it up.
#   scripts/flags.sh show
#   scripts/flags.sh set order-intake on|off
#   scripts/flags.sh set order-stock-precheck <percent>
#   scripts/flags.sh set max-order-lines-wholesale <n>
#   scripts/flags.sh reset                      (back to flags/flags.json from the repo)
# The edited file passes scripts/check-flags.py before it goes in; flagd must be running.
set -euo pipefail

cd "$(dirname "$0")/.."   # 23-feature-flags
PROJECT="${PROJECT:-hephaestus-23}"
TMP=target/flags.json.edit
# Git Bash would rewrite "flagd:/flags/..." as a Windows path
export MSYS_NO_PATHCONV=1

compose() { docker compose -p "$PROJECT" "$@"; }
pull() { mkdir -p target && compose cp flagd:/flags/flags.json "$TMP" >/dev/null; }
push() {
    python3 scripts/check-flags.py "$TMP" >/dev/null || { python3 scripts/check-flags.py "$TMP"; exit 1; }
    compose cp "$TMP" flagd:/flags/flags.json >/dev/null
}

case "${1:-}" in
show)
    pull
    cat "$TMP"
    ;;
set)
    [ $# -eq 3 ] || { echo "usage: $0 set <setting> <value>" >&2; exit 2; }
    pull
    python3 scripts/flags_edit.py "$TMP" "$2" "$3"
    push
    echo "$2 = $3"
    ;;
reset)
    mkdir -p target && cp flags/flags.json "$TMP"
    push
    echo "flags reset to flags/flags.json"
    ;;
*)
    sed -n '2,8p' "$0" >&2
    exit 2
    ;;
esac
