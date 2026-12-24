#!/usr/bin/env bash
# The rule of the duels on made-up measurements: who wins is decided by the report, so the report needs a test.
#   30-polyglot-persistence/scripts/test/duel-report-fixture.sh
set -euo pipefail
cd "$(dirname "$0")/../.."   # 30-polyglot-persistence
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
fail() { echo "FAIL  $*" >&2; cat "$work/out" >&2; exit 1; }

# measured <three p95 of PostgreSQL> <three p95 of the other> <PostgreSQL can: true|false> <the other can> [failed]
measured() {
    python3 - "$work" "$@" << 'PY'
import json, sys
directory, postgres, other, can_postgres, can_other, failed = (sys.argv[1:] + ["0"])[:6]
def write(name, rows):
    with open(f"{directory}/{name}.ndjson", "w", encoding="utf-8") as f:
        f.writelines(json.dumps(r) + "\n" for r in rows)
def runs(side, p95s):
    for n, p95 in enumerate(p95s.split(), 1):
        one = {"count": 100, "p50": int(p95) / 2, "p95": int(p95)}
        yield {"side": side, "run": n, "failed": int(failed), "ops": {"exact": one, "all": one}}
write("runs", [*runs("PostgreSQL", postgres), *runs("Other", other)])
write("abilities", [{"side": s, "ability": a, "ok": ok} for s, can in (("PostgreSQL", can_postgres), ("Other", can_other))
                    for a, ok in (("words", True), ("typos", can == "true"))])
write("sizes", [{"side": "PostgreSQL", "what": "index", "bytes": 2500000}, {"side": "Other", "what": "index", "bytes": 1000000}])
PY
}
# expect <exit code> <text> <case>
expect() {
    local code=0
    python3 scripts/duel_report.py report "$work" > "$work/out" 2>&1 || code=$?
    [ "$code" = "$1" ] || fail "$3: exit $code, not $1"
    grep -qF -- "$2" "$work/out" || fail "$3: no \"$2\""
    echo "ok    $3"
}

measured "1000 1000 1000" "2000 2000 2000" false true
expect 0 "VERDICT  Other wins: only it can do typos" "can what PostgreSQL cannot, although slower"
measured "3000 3000 3000" "1000 1000 1000" true true
expect 0 "VERDICT  Other wins: its p95 is 3.00 times better" "exactly three times faster"
measured "2900 2900 2900" "1000 1000 1000" true true
expect 0 "VERDICT  PostgreSQL is enough: the p95 of Other is 2.90 times better" "2.9 times faster is not enough"
measured "1000 1000 1000" "4000 4000 4000" true false
expect 0 "VERDICT  PostgreSQL is enough: the p95 of Other is 4.00 times worse" "slower and can less"
measured "2000 9000 2100" "1000 1000 1000" true true
expect 0 "VERDICT  PostgreSQL is enough: the p95 of Other is 2.10 times better" "the median counts, not one bad run"
expect 0 "| index | 2.5 | 1.0 |" "space in MB"
measured "1000 1000 1000" "1000 1000 1000" true true 1
expect 1 "requests failed" "failed requests make no verdict"
measured "1000 1000 1000" "1000 1000" true true
expect 1 "different number of runs" "a missing run makes no verdict"
