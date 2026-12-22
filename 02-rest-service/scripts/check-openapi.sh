#!/usr/bin/env bash
# Breaking-change check of the Catalog REST contract (catalog-api.yaml) with oasdiff: fails on every ERR-level
# change against the contract as it was before this change.
#   scripts/check-openapi.sh                    against the merge base with origin/main (local runs)
#   scripts/check-openapi.sh HEAD^1             against a git revision (CI: the base of a PR merge, or the previous main)
#   scripts/check-openapi.sh --files BASE REV   two files (scripts/test/check-openapi-selftest.sh)
# Additive changes pass; a break needs a new API version (API-Version header), not an edit of version 1.
# oasdiff is downloaded once into target/tools and checked against its pinned SHA-256; OASDIFF=<path> uses another.
set -euo pipefail
cd "$(dirname "$0")/.."   # 02-rest-service

CONTRACT=catalog/src/main/resources/static/catalog-api.yaml
OASDIFF_VERSION=1.46.0

# Pinned from the release's checksums.txt (https://github.com/oasdiff/oasdiff/releases/tag/v1.46.0)
asset_sha256() {
    case "$1" in
        linux_amd64) echo f426537c8798109d096d2b72e63b02bfcc1de03f3b732c215032b872f76b39c9 ;;
        linux_arm64) echo 10b4eaab5e1f43021a9963b9087710b0603c430cb14b24c5897568cffce275a9 ;;
        windows_amd64) echo 972b2ebd524e16100839f1e476f4844df4fa2e3ed88ccbabc3e5406eb48a5474 ;;
        darwin_all) echo a3e21a4d715f4b53ab2cef7cc5c8ec3da5916eefb60c318bf34a829ec0ab05ec ;;
        *) echo "no oasdiff build for $1" >&2; return 1 ;;
    esac
}

install_oasdiff() {
    local os arch platform exe dir archive
    case "$(uname -s)" in
        Linux) os=linux ;;
        Darwin) os=darwin ;;
        MINGW* | MSYS* | CYGWIN*) os=windows ;;
        *) echo "unsupported OS $(uname -s)" >&2; return 1 ;;
    esac
    case "$(uname -m)" in
        x86_64 | amd64) arch=amd64 ;;
        aarch64 | arm64) arch=arm64 ;;
        *) echo "unsupported CPU $(uname -m)" >&2; return 1 ;;
    esac
    platform="${os}_${arch}"
    [ "$os" != darwin ] || platform=darwin_all
    exe=oasdiff
    [ "$os" != windows ] || exe=oasdiff.exe
    dir="target/tools/oasdiff-$OASDIFF_VERSION"
    OASDIFF="$dir/$exe"
    [ -x "$OASDIFF" ] && return 0
    mkdir -p "$dir"
    archive="$dir/oasdiff.tar.gz"
    curl -sSfL -o "$archive" \
        "https://github.com/oasdiff/oasdiff/releases/download/v$OASDIFF_VERSION/oasdiff_${OASDIFF_VERSION}_${platform}.tar.gz"
    echo "$(asset_sha256 "$platform")  $archive" | sha256sum -c --quiet - \
        || { rm -f "$archive"; echo "oasdiff archive checksum mismatch" >&2; return 1; }
    tar -xzf "$archive" -C "$dir" "$exe"
    rm -f "$archive"
}

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

if [ "${1:-}" = --files ]; then
    [ $# -eq 3 ] || { echo "usage: scripts/check-openapi.sh --files BASE REVISION" >&2; exit 2; }
    cp "$2" "$work/base.yaml"
    cp "$3" "$work/revision.yaml"
    label="$2 -> $3"
else
    if [ -n "${1:-}" ]; then
        base=$(git rev-parse --verify "$1^{commit}")
    else
        base=$(git merge-base origin/main HEAD)
    fi
    # A contract that did not exist at the base is new: nothing to break
    if ! git show "$base:02-rest-service/$CONTRACT" > "$work/base.yaml" 2> /dev/null; then
        echo "openapi breaking: no contract at ${base:0:12}, nothing to compare"
        exit 0
    fi
    cp "$CONTRACT" "$work/revision.yaml"
    label="$CONTRACT against ${base:0:12}"
fi

[ -n "${OASDIFF:-}" ] || install_oasdiff
OASDIFF="$(cd "$(dirname "$OASDIFF")" && pwd)/$(basename "$OASDIFF")"
# Plain relative paths: the Windows build of oasdiff does not understand /tmp paths of Git Bash
(cd "$work" && "$OASDIFF" breaking base.yaml revision.yaml --fail-on ERR) \
    || { echo "openapi breaking: FAILED ($label) - a break needs a new API version" >&2; exit 1; }
echo "openapi breaking: OK ($label)"
