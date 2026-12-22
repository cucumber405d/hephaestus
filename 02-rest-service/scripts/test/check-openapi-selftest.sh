#!/usr/bin/env bash
# check-openapi.sh must fail on each kind of break and pass an additive change. Each case edits a copy of
# catalog-api.yaml with sed; an edit that no longer changes the file (the contract drifted) fails the selftest
# instead of passing silently. Needs curl on the first run (oasdiff download) or OASDIFF=<path>.
set -euo pipefail
cd "$(dirname "$0")/../.."   # 02-rest-service

CONTRACT=catalog/src/main/resources/static/catalog-api.yaml
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
failed=0

# case <name> <expect: break rule id | pass> <sed arguments...>
case_() {
    local name=$1 expect=$2 out status
    shift 2
    sed "$@" "$CONTRACT" > "$work/$name.yaml"
    if cmp -s "$CONTRACT" "$work/$name.yaml"; then
        echo "FAIL $name: the edit changed nothing (contract drifted: update the case)" >&2
        failed=1
        return
    fi
    set +e
    out=$(bash scripts/check-openapi.sh --files "$CONTRACT" "$work/$name.yaml" 2>&1)
    status=$?
    set -e
    if [ "$expect" = pass ]; then
        [ $status -eq 0 ] && { echo "ok   $name: additive change passes"; return; }
    else
        [ $status -ne 0 ] && grep -q "\[$expect\]" <<< "$out" && { echo "ok   $name: caught as $expect"; return; }
    fi
    echo "FAIL $name: exit $status, expected $expect" >&2
    echo "$out" >&2
    failed=1
}

# A request field becomes required: old clients do not send it
case_ new-required-field new-required-request-property \
    -e 's/^      required: \[name\]$/      required: [name, code]/' \
    -e '/^      required: \[name, code\]$/,/^    Category:$/ s/^    Category:$/        code:\n          type: string\n    Category:/'
# A query parameter accepts less than before: old clients send what is now refused
case_ shorter-query request-parameter-max-length-decreased \
    -e '/^        - name: q$/,/maxLength/ s/maxLength: 100/maxLength: 50/'
# A response field may now be null: old clients do not expect it
case_ nullable-response response-property-became-nullable \
    -e '/^    Category:$/,/^    Money:$/ s/^          type: string$/          type: [string, "null"]/'
# A required response field disappears: old clients read it
case_ removed-response-field response-required-property-removed \
    -e 's/^      required: \[id, name\]$/      required: [id]/' \
    -e '/^    Category:$/,/^    Money:$/ { /^        name:$/ { N; d } }'
# An optional response field is added: old clients ignore it
case_ added-optional-field pass \
    -e 's/^    Money:$/    CategoryNote:\n      type: object\n      properties:\n        text:\n          type: string\n    Money:/'

[ $failed -eq 0 ] && echo "check-openapi selftest: OK" || { echo "check-openapi selftest: FAILED" >&2; exit 1; }
