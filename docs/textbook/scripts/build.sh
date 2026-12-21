#!/usr/bin/env bash
# Builds the textbook (site and PDFs) in the toolchain container; output in docs/textbook/build/.
# Fails on any warning: an include or a tag that cannot be resolved stops the build.
#   docs/textbook/scripts/build.sh
set -euo pipefail
cd "$(dirname "$0")/.."   # docs/textbook
# -T and </dev/null: no terminal and no stdin for the container, so it neither needs a TTY (CI, redirected output)
# nor swallows the next lines of a pasted command block
MSYS_NO_PATHCONV=1 docker compose --profile build run --rm --build -T build </dev/null
echo "ok    site in docs/textbook/build/site (docker compose -f docs/textbook/compose.yaml up -d site -> http://localhost:8090)"
