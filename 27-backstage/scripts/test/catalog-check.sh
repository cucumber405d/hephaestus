#!/usr/bin/env bash
# The catalog against the repository, then a fixture: a fake subproject 99-fixture must be reported.
#   27-backstage/scripts/test/catalog-check.sh        (needs python3 with PyYAML)
set -euo pipefail
cd "$(dirname "$0")/../../.."   # repository root
python3 -c "import yaml" 2>/dev/null || python3 -m pip install --quiet --user pyyaml
python3 27-backstage/scripts/catalog_check.py .
fixture=$(mktemp -d)
trap 'rm -rf "$fixture"' EXIT
mkdir -p "$fixture/27-backstage" "$fixture/99-fixture"
cp -r 27-backstage/catalog 27-backstage/techdocs.list "$fixture/27-backstage/"
for d in [0-9][0-9]-*/; do mkdir -p "$fixture/$d"; done
out=$(python3 27-backstage/scripts/catalog_check.py "$fixture" || true)
echo "$out" | grep -q "subproject 99-fixture has no Component" || { echo "FAIL the fixture subproject was not reported: $out"; exit 1; }
echo "ok    fixture: a subproject without a Component is reported"
