#!/usr/bin/env bash
# Builds the textbook (site, later also the PDF) in the toolchain container; output in docs/textbook/build/.
# Fails on any warning: an include or a tag that cannot be resolved stops the build.
#   docs/textbook/scripts/build.sh
set -euo pipefail
cd "$(dirname "$0")/.."   # docs/textbook
MSYS_NO_PATHCONV=1 docker compose --profile build run --rm --build build
echo "ok    site in docs/textbook/build/site (docker compose -f docs/textbook/compose.yaml up -d site -> http://localhost:8090)"
