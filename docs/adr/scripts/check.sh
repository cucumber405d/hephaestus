#!/usr/bin/env bash
# The ADR files against their registry docs/adr/README.md (rules in adr_check.py), then broken copies that must be
# reported: a missing row, a different status, a gap in the numbers, a successor without its predecessor, a dead link.
#   docs/adr/scripts/check.sh        (needs python3)
set -euo pipefail
cd "$(dirname "$0")/../../.."   # repository root
CHECK=docs/adr/scripts/adr_check.py

python3 "$CHECK" docs/adr

fixture=$(mktemp -d)
trap 'rm -rf "$fixture"' EXIT
adr() {   # adr <file> <status> <text>
    printf -- '---\nstatus: %s\ndate: 2026-01-01\ndecision-makers: X\nscope: X\n---\n\n# ADR-%s: Title\n\n%s\n' \
        "$2" "${1:0:4}" "$3" > "$fixture/$1"
}
good() {
    rm -f "$fixture"/*.md
    adr 0000-a.md accepted "Text"
    adr 0001-b.md "superseded by ADR-0002" "Text"
    adr 0002-c.md accepted "Replaces [ADR-0001](0001-b.md)"
    cat > "$fixture/README.md" <<'MD'
| № | Решение | Статус | Область |
|---|---|---|---|
| [0000](0000-a.md) | A | accepted | X |
| [0001](0001-b.md) | B | superseded by [0002](0002-c.md) | X |
| [0002](0002-c.md) | C | accepted | X |
MD
}
expect() {   # expect <text>: the fixture must be reported with it
    if out=$(python3 "$CHECK" "$fixture"); then echo "FAIL  fixture passed, expected: $1" >&2; exit 1; fi
    grep -qF "$1" <<< "$out" || { echo "FAIL  not reported: $1" >&2; echo "$out" >&2; exit 1; }
}

good; python3 "$CHECK" "$fixture" > /dev/null || { echo "FAIL  the good fixture was reported" >&2; exit 1; }
good; sed -i '/^| \[0002\]/d' "$fixture/README.md"; expect "0002-c.md: no row in README.md"
good; sed -i 's/^status: accepted/status: rejected/' "$fixture/0000-a.md"; expect "0000-a.md: status rejected, in README.md accepted"
good; rm "$fixture/0000-a.md"; expect "files: numbers must run without gaps and duplicates, first wrong one: 0001"
good; adr 0002-c.md accepted "Text"; expect "0002-c.md: does not link to 0001-b.md, which it supersedes"
good; adr 0000-a.md accepted "See [spec](../nowhere.md)"; expect "0000-a.md: broken link ../nowhere.md"
echo "ok    fixtures: missing row, status, gap, successor and dead link are reported"
