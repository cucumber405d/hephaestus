#!/usr/bin/env bash
# check-version.sh accepts the repository and catches a forgotten file, a second version and a file nobody marked.
set -euo pipefail
cd "$(dirname "$0")/../../.."   # repository root
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
CHECK=14-contracts-grpc/scripts/check-version.sh
"$CHECK" >/dev/null || { "$CHECK"; exit 1; }

prepare() {
    rm -rf "${TMP:?}"/*
    mkdir -p "$TMP/14-contracts-grpc/contracts"
    cp release-please-config.json .release-please-manifest.json "$TMP/"
    git ls-files 14-contracts-grpc | grep -v "/docs/" | while read -r f; do
        [ -f "$f" ] || continue
        if grep -q x-release-please-version "$f"; then mkdir -p "$TMP/$(dirname "$f")"; cp "$f" "$TMP/$f"; fi
    done
}
expect() {   # expect <text>
    local out code=0
    out=$("$CHECK" "$TMP") || code=$?
    if [ "$code" != 1 ] || ! grep -q -- "$1" <<< "$out"; then echo "FAIL  expected '$1', got $code: $out" >&2; exit 1; fi
}
prepare
"$CHECK" "$TMP" >/dev/null || { echo "FAIL  the copy is not accepted" >&2; exit 1; }
sed -i '/x-release-please-version/s/[0-9]*\.[0-9]*\.[0-9]*/9.9.9/' "$TMP/14-contracts-grpc/compose.yaml"
expect "compose.yaml: 9.9.9"
prepare
sed -i '/x-release-please-version/d' "$TMP/14-contracts-grpc/ordering/pom.xml"
expect "ordering/pom.xml: in release-please-config.json, but nothing is marked"
prepare
echo "# 1.2.0 x-release-please-version" > "$TMP/14-contracts-grpc/new.yaml"
expect "new.yaml: marked, but not in release-please-config.json"
echo "check-version OK"
