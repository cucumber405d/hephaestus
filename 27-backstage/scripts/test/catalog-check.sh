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

# An API whose definition names a missing repository file, and a Component providing an API nobody declares
fixture2=$(mktemp -d)
trap 'rm -rf "$fixture" "$fixture2"' EXIT
mkdir -p "$fixture2/27-backstage"
cp -r 27-backstage/catalog 27-backstage/techdocs.list "$fixture2/27-backstage/"
for d in [0-9][0-9]-*/; do mkdir -p "$fixture2/$d"; done
cp -r 14-contracts-grpc/contracts "$fixture2/14-contracts-grpc/"
cat >> "$fixture2/27-backstage/catalog/apis.yaml" <<'YAML'
---
apiVersion: backstage.io/v1alpha1
kind: API
metadata:
  name: fixture-missing-file
spec:
  type: openapi
  lifecycle: production
  owner: hephaestus
  definition:
    $text: https://github.com/cucumber405d/hephaestus/blob/main/99-nowhere/api.yaml
YAML
sed -i 's/^  - forge-events-asyncapi$/  - forge-events-asyncapi\n  - fixture-undeclared-api/' "$fixture2/27-backstage/catalog/components.yaml"
out=$(python3 27-backstage/scripts/catalog_check.py "$fixture2" || true)
echo "$out" | grep -q "API fixture-missing-file: definition 99-nowhere/api.yaml does not exist" \
  || { echo "FAIL a definition naming a missing file was not reported: $out"; exit 1; }
echo "ok    fixture: an API definition naming a missing file is reported"
echo "$out" | grep -q "Component 14-contracts-grpc provides unknown API fixture-undeclared-api" \
  || { echo "FAIL an undeclared provided API was not reported: $out"; exit 1; }
echo "ok    fixture: a Component providing an undeclared API is reported"
