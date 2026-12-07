#!/usr/bin/env bash
# Fails when any secret value of 21 appears in the given files (logs of scripts, e2e, drills, CI). The values: the
# OpenBao seal key, the OAuth2 client secrets and test users' passwords in OpenBao, the Keycloak admin password - read
# from the cluster (lib.sh secret_values), or from SECRET_VALUES
# (newline-separated, for the self-test). Values shorter than 8 characters are ignored (they would match by chance).
# The report names the file and line number, never the value.
#   scripts/test/no-secrets-in-output.sh <file>...
set -euo pipefail
HERE="$(cd "$(dirname "$0")/.." && pwd)"   # scripts; file arguments stay relative to the caller
values=$(mktemp)
# lib.sh installs its own EXIT trap: this one replaces it and calls it, so the file of values never outlives the run
cleanup() { rm -f "$values" "$values.long"; ! declare -F cleanup_lib >/dev/null || cleanup_lib; }
trap cleanup EXIT
if [ -n "${SECRET_VALUES:-}" ]; then
    printf '%s\n' "$SECRET_VALUES" > "$values"
else
    source "$HERE/lib.sh"
    trap cleanup EXIT
    secret_values > "$values"
fi
awk 'length($0) >= 8' "$values" > "$values.long"; mv "$values.long" "$values"
[ -s "$values" ] || { echo "no secret values to look for" >&2; exit 2; }
found=0
for f in "$@"; do
    if lines=$(grep -n -F -f "$values" "$f" | cut -d: -f1 | tr '\n' ' '); [ -n "$lines" ]; then
        echo "LEAK  $f: line(s) $lines" >&2
        found=1
    fi
done
[ "$found" = 0 ] && echo "no secret values in $# file(s)"
exit "$found"
