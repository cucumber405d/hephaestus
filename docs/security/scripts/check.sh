#!/usr/bin/env bash
# The threat model and the ASVS list against the repository (rules in security_check.py), then broken copies that must
# be reported: a dead link, a renamed test, a covered threat or a met requirement without a test, a number twice, a
# number forgotten.
#   docs/security/scripts/check.sh        (needs python3)
set -euo pipefail
cd "$(dirname "$0")/../../.."   # repository root
export PYTHONUTF8=1
CHECK=docs/security/scripts/security_check.py

python3 "$CHECK" docs/security docs/security/scripts/asvs-5.0.0-l1.txt

fixture=$(mktemp -d)
trap 'rm -rf "$fixture"' EXIT
good() {
    mkdir -p "$fixture/docs" "$fixture/app/src/test/java"
    echo "class App {}" > "$fixture/app/App.java"
    echo "class AppTest { void refuses() {} }" > "$fixture/app/src/test/java/AppTest.java"
    printf 'V1.1.1\nV1.1.2\nV2.1.1\n' > "$fixture/level.txt"
    cat > "$fixture/docs/threat-model.md" <<'MD'
| № | Угроза | Где | Защита | Код | Тест | Статус |
|---|---|---|---|---|---|---|
| S1 | A | app | B | [App](../app/App.java) | [AppTest.refuses](../app/src/test/java/AppTest.java) | закрыта |
| T1 | A | app | — | — | — | принята: учебный стенд |
| D1 | A | app | — | — | — | открыта: нет лимита |
MD
    cat > "$fixture/docs/asvs-l1.md" <<'MD'
| Номер | О чём | Где | Статус | Код | Тест | Замечание |
|---|---|---|---|---|---|---|
| V1.1.1 | A | 02 | выполнено | [App](../app/App.java) | [AppTest.refuses](../app/src/test/java/AppTest.java) | |
| V1.1.2 | A | 02 | не выполнено | — | — | нет теста |

## Не относится

- V2.1.1 — нет файлов.
MD
}
run() { python3 "$CHECK" "$fixture/docs" "$fixture/level.txt"; }
expect() {   # expect <text>: the fixture must be reported with it
    if out=$(run); then echo "FAIL  fixture passed, expected: $1" >&2; exit 1; fi
    grep -qF -- "$1" <<< "$out" || { echo "FAIL  not reported: $1" >&2; echo "$out" >&2; exit 1; }
}
threats="$fixture/docs/threat-model.md"
asvs="$fixture/docs/asvs-l1.md"

good; run > /dev/null || { echo "FAIL  the good fixture was reported" >&2; run >&2; exit 1; }
good; rm "$fixture/app/App.java"; expect "broken link ../app/App.java"
good; sed -i 's/refuses/accepts/' "$fixture/app/src/test/java/AppTest.java"; expect "AppTest.java has no test refuses"
good; sed -i '/^| V1.1.1/s/| \[AppTest[^|]*|/| — |/' "$asvs"; expect "V1.1.1: met, but names no test"
good; sed -i '/^| V1.1.1/s/| \[AppTest[^|]*|/| [App](..\/app\/App.java) |/' "$asvs"; expect "V1.1.1: met, but names no test"
good; sed -i '/^| V1.1.1/s/| \[App\][^|]*|/| — |/' "$asvs"; expect "V1.1.1: met, but names no code"
good; sed -i '/^| V1.1.2/s/нет теста/ /' "$asvs"; expect "V1.1.2: not met, but gives no reason"
good; sed -i '/^| V1.1.2/s/не выполнено/почти/' "$asvs"; expect "V1.1.2: unknown status"
good; sed -i 's/^- V2.1.1/- V2.1.1, V1.1.1/' "$asvs"; expect "V1.1.1: listed 2 times"
good; sed -i '/^- V2.1.1/d' "$asvs"; expect "V2.1.1: missing"
good; sed -i 's/^- V2.1.1/- V2.1.1, V9.9.9/' "$asvs"; expect "V9.9.9: no requirement of this level"
good; sed -i '/^| S1/s/| \[AppTest[^|]*|/| — |/' "$threats"; expect "S1: covered, but names no test"
good; sed -i 's/принята: учебный стенд/принята/' "$threats"; expect "T1: accepted or open, but gives no reason"
good; sed -i 's/^| D1/| T1/' "$threats"; expect "T1: listed 2 times"
good; sed -i '/^| [A-Z][0-9]/d' "$threats"; expect "threat-model.md: no table of threats"
echo "ok    fixtures: dead links, renamed tests, missing tests, code and reasons, wrong and double numbers are reported"
