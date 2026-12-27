#!/usr/bin/env bash
# The reference pages of the textbook are what its text gives, and the check notices when they are not. Needs python3.
set -euo pipefail
cd "$(dirname "$0")/../../../.."   # repository root
export PYTHONUTF8=1
python3 docs/textbook/scripts/reference.py --check
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
mkdir -p "$work/docs/textbook"
cp -R docs/textbook/ru docs/textbook/scripts "$work/docs/textbook/"
for folder in [0-3][0-9]-*/; do mkdir "$work/$folder"; done
check() { python3 "$work/docs/textbook/scripts/reference.py" --check > /dev/null 2>&1; }
check || { echo "FAIL  the copy is not clean"; exit 1; }
printf '\n*Новое слово* (*_new word_*) — его нет в указателе.\n' >> "$work/docs/textbook/ru/modules/ROOT/pages/improve/dora.adoc"
if check; then echo "FAIL  a new term goes unnoticed"; exit 1; fi
cp docs/textbook/ru/modules/ROOT/pages/improve/dora.adoc "$work/docs/textbook/ru/modules/ROOT/pages/improve/"
mkdir "$work/39-new"
if check; then echo "FAIL  a new subproject goes unnoticed"; exit 1; fi
rmdir "$work/39-new"
printf '{"no such term": "x"}\n' > "$work/docs/textbook/scripts/terms.json"
if check; then echo "FAIL  a correction for a term that is gone goes unnoticed"; exit 1; fi
echo "ok    fixtures: a new term, a new subproject and a stale correction are reported"

# Without the init line a Mermaid diagram draws its texts as HTML, and the PDF shows empty boxes
python3 - <<'PY'
import pathlib, re, sys
bad = []
for page in sorted(pathlib.Path("docs/textbook/ru/modules/ROOT/pages").rglob("*.adoc")):
    for block in re.findall(r"^\[mermaid[^\]]*\]\n(?:\.\.\.\.|----)\n([^\n]*)", page.read_text(encoding="utf-8"), re.M):
        if '"htmlLabels": false' not in block:
            bad.append(f"{page}: a mermaid diagram starts with '{block[:40]}'")
print("\n".join("FAIL  " + b for b in bad) or "ok    every Mermaid diagram keeps its texts in the PDF")
sys.exit(1 if bad else 0)
PY
