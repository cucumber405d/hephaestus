#!/usr/bin/env bash
# Builds the portal image hephaestus/backstage:local: yarn install, tsc and build:backend in a Linux container
# (node:24; no Python or Visual Studio Build Tools on Windows), then docker build with context 27-backstage.
#   27-backstage/scripts/build-image.sh        (~5-10 min, first run longer)
set -euo pipefail
cd "$(dirname "$0")/.."   # 27-backstage
app="$(pwd)/app"
case "$(uname -s)" in MINGW*|MSYS*) app="$(cygpath -m "$app")" ;; esac
MSYS_NO_PATHCONV=1 docker run --rm \
    -v "$app:/app" -v hephaestus-27-node-modules:/app/node_modules -v hephaestus-27-yarn-cache:/root/.yarn/berry \
    -e COREPACK_ENABLE_DOWNLOAD_PROMPT=0 -e CI=true -w /app node:24 \
    bash -c "corepack enable && yarn install --immutable && yarn tsc && yarn build:backend"
# TechDocs sources for the image: for each directory in techdocs.list its README as the start page, its docs/ without
# the superpowers working papers, and a generated mkdocs.yml (navigation follows the files)
rm -rf .build/techdocs && mkdir -p .build/techdocs
grep -v '^#' techdocs.list | sed '/^\s*$/d' | while read -r dir; do
    name=$([ "$dir" = . ] && echo root || echo "$dir")
    src="../$dir"; out=".build/techdocs/$name"
    mkdir -p "$out/docs"
    if [ -d "$src/docs" ]; then (cd "$src/docs" && tar cf - --exclude=superpowers --exclude=review .) | (cd "$out/docs" && tar xf -); fi
    [ -f "$src/README.md" ] && cp "$src/README.md" "$out/docs/index.md"
    printf 'site_name: %s\ndocs_dir: docs\nplugins:\n  - techdocs-core\n' "$([ "$dir" = . ] && echo Hephaestus || echo "$dir")" > "$out/mkdocs.yml"
done
DOCKER_BUILDKIT=1 docker build -t hephaestus/backstage:local .
echo "image: hephaestus/backstage:local"
