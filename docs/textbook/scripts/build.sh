#!/usr/bin/env bash
# Builds the textbook (site and PDFs) in the toolchain container; output in docs/textbook/build/.
# Fails on any warning: an include or a tag that cannot be resolved stops the build.
#   docs/textbook/scripts/build.sh          site only (fast: for writing)
#   docs/textbook/scripts/build.sh --pdf    site + one PDF per part
#   docs/textbook/scripts/build.sh --all    site + parts + the whole book (CI, before a merge)
set -euo pipefail
cd "$(dirname "$0")/.."   # docs/textbook
# tag::modes[]
case "${1:-}" in
  "") pdf=() ;;
  --pdf) pdf=(--extension pdf) ;;
  --all) pdf=(--extension pdf --extension book) ;;
  *) echo "usage: build.sh [--pdf|--all]" >&2; exit 2 ;;
esac
# -T and </dev/null: no terminal and no stdin for the container, so it neither needs a TTY (CI, redirected output)
# nor swallows the next lines of a pasted command block
MSYS_NO_PATHCONV=1 docker compose --profile build run --rm --build -T build antora --stacktrace "${pdf[@]}" antora-playbook.yml </dev/null
# end::modes[]
echo "ok    site in docs/textbook/build/site (docker compose -f docs/textbook/compose.yaml up -d site -> http://localhost:8090)"
