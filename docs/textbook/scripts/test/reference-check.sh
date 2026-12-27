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

# A part's first page lists its chapters by hand: a chapter that is only in the menu is missing there
parts_check() {   # parts_check <ROOT module>
    python3 - "$1" <<'PY'
import pathlib, re, sys
root = pathlib.Path(sys.argv[1])
parts = []
for stars, page in re.findall(r"^(\*+) xref:([\w/-]+\.adoc)", (root / "nav.adoc").read_text(encoding="utf-8"), re.M):
    if len(stars) == 1:
        parts.append((page, []))
    else:
        parts[-1][1].append((len(stars) - 1, page))
bad = 0
for index, chapters in parts:
    text = (root / "pages" / index).read_text(encoding="utf-8")
    listed = [(len(s), p) for s, p in re.findall(r"^(\*+) xref:([\w/-]+\.adoc)", text, re.M)]
    if listed != chapters:
        bad += 1
        lost = [p for _, p in chapters if p not in [q for _, q in listed]]
        print(f"FAIL  {index}: its list of chapters is not the navigation's, missing: {', '.join(lost) or 'none (order or level)'}")
sys.exit(1 if bad else 0)
PY
}
parts_check docs/textbook/ru/modules/ROOT
sed -i '/cloud-native.adoc/d' "$work/docs/textbook/ru/modules/ROOT/pages/design/index.adoc"
if parts_check "$work/docs/textbook/ru/modules/ROOT" > /dev/null; then echo "FAIL  a chapter missing in its part goes unnoticed"; exit 1; fi
echo "ok    every part lists all its chapters; a missing one is reported"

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

# The book speaks to its reader, not about our work on it: every chapter is held against every kind of working note
python3 docs/textbook/scripts/finished.py
notes=("Этого пока нет." "Так вышло по решению Dmitry." "Это нашло ревью, а ревью нашло многое." "Порт занят с 7 декабря 2026 года."
       "Планы лежат в docs/superpowers." "При проверке вышло девять." ".В {hephaestus}")
for note in "${notes[@]}"; do
    rm -rf "$work/pages"; mkdir -p "$work/pages"
    printf '= 1.1 Глава\n\n%s\n' "$note" > "$work/pages/chapter.adoc"
    if python3 docs/textbook/scripts/finished.py "$work/pages" > /dev/null; then echo "FAIL  goes unnoticed: $note"; exit 1; fi
done
echo "ok    fixtures: each of the ${#notes[@]} kinds of working notes is reported"
