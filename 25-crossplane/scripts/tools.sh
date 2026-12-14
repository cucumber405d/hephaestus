#!/usr/bin/env bash
# The crossplane CLI of the platform's Crossplane version into 25-crossplane/target/bin (for "crossplane render").
# Prints the path. Linux (CI) and Windows (Git Bash) on amd64.
#   25-crossplane/scripts/tools.sh
set -euo pipefail
cd "$(dirname "$0")/.."   # 25-crossplane
VERSION="${CROSSPLANE_VERSION:-v2.5.0}"
case "$(uname -s)" in
    Linux*) OS=linux; EXE="" ;;
    MINGW*|MSYS*|CYGWIN*) OS=windows; EXE=".exe" ;;
    Darwin*) OS=darwin; EXE="" ;;
    *) echo "unsupported OS $(uname -s)" >&2; exit 1 ;;
esac
BIN="target/bin/crossplane$EXE"
if [ ! -x "$BIN" ] || [ "$("$BIN" version --client 2>/dev/null | grep -o 'v[0-9.]*' | head -1)" != "$VERSION" ]; then
    mkdir -p target/bin
    # Since v2.3 the CLI is its own project: cli.crossplane.io, binary "crossplane" (before: releases.crossplane.io, "crank")
    curl -fsSL -o "$BIN" "https://cli.crossplane.io/stable/$VERSION/bin/${OS}_amd64/crossplane$EXE"
    chmod +x "$BIN"
fi
echo "$BIN"
