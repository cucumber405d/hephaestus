#!/usr/bin/env bash
# "crossplane render" for every case in test/render/<case>/ (xr.yaml, optional observed.yaml and composition.yaml, expected.yaml): the
# composition of the XR's kind renders to the expected resources. No cluster; the functions run in Docker.
#   25-crossplane/scripts/test/render-check.sh        (needs Docker, python3 with PyYAML)
set -euo pipefail
cd "$(dirname "$0")/../.."   # 25-crossplane
python3 -c "import yaml" 2>/dev/null || python3 -m pip install --quiet --user pyyaml
CROSSPLANE=$(scripts/tools.sh)
mkdir -p target
failed=0
for dir in test/render/*/; do
    case=$(basename "$dir")
    kind=$(sed -n 's/^kind: //p' "$dir/xr.yaml" | head -1 | tr -d '\r' | tr '[:upper:]' '[:lower:]')
    # A case may bring its own composition (the patch-and-transform example); otherwise the one of its kind
    composition="apis/$kind/composition.yaml"
    [ -f "$dir/composition.yaml" ] && composition="$dir/composition.yaml"
    args=("$dir/xr.yaml" "$composition" test/render/functions.yaml)
    [ -f "$dir/observed.yaml" ] && args+=(--observed-resources="$dir/observed.yaml")
    # Since the CLI became its own project (v2.3) "render" is a subcommand of "composition"
    if ! "$CROSSPLANE" composition render "${args[@]}" > "target/render-$case.yaml" 2> "target/render-$case.err"; then
        echo "FAIL $case: render failed: $(grep -v '^\s*$' "target/render-$case.err" | tail -1)"
        failed=1
        continue
    fi
    actual=$(python3 scripts/render_normalize.py < "target/render-$case.yaml")
    expected=$(python3 scripts/render_normalize.py < "$dir/expected.yaml")
    if [ "$actual" != "$expected" ]; then
        echo "FAIL $case:"
        diff <(echo "$expected") <(echo "$actual") || true
        failed=1
    else
        echo "ok    $case"
    fi
done
[ "$failed" = 0 ] || exit 1
echo "RENDER OK"
