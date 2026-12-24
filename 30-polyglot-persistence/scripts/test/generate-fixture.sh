#!/usr/bin/env bash
# The generator promises the same file for the same count and seed: the duels and the committed sample rest on it.
#   30-polyglot-persistence/scripts/test/generate-fixture.sh
set -euo pipefail
cd "$(dirname "$0")/../.."   # 30-polyglot-persistence
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
fail() { echo "FAIL  $*" >&2; exit 1; }

python3 scripts/generate.py 5000 > "$work/a"
python3 scripts/generate.py 5000 > "$work/b"
python3 scripts/generate.py 5000 31 > "$work/other"
cmp -s "$work/a" "$work/b" || fail "the same seed gave two different files"
! cmp -s "$work/a" "$work/other" || fail "another seed gave the same file"
[ "$(wc -l < "$work/a")" -eq 5000 ] || fail "not 5000 items"
[ "$(grep -o '"id": "[^"]*"' "$work/a" | sort -u | wc -l)" -eq 5000 ] || fail "ids are not unique"
for text in '"category": "WEAPONS"' '"category": "ARMOR"' '"category": "TOOLS"' Schmiedehammer Plattenrüstung; do
    grep -q "$text" "$work/a" || fail "no $text"
done
# The Java tests use the committed sample, the duels the generator: both must be the same data
python3 scripts/generate.py 1000 | cmp -s - <(tr -d '\r' < duel/sample.ndjson) || fail "duel/sample.ndjson is not generate.py 1000"
python3 - << 'PY' || fail "duel/queries.json is not 18 queries, 3 of each kind"
import collections, json
kinds = collections.Counter(q["kind"] for q in json.load(open("duel/queries.json", encoding="utf-8"))["queries"])
raise SystemExit(sorted(kinds.values()) != [3] * 6)
PY
echo "ok    generator fixture"
