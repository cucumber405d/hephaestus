#!/usr/bin/env bash
# Collects the files of a book release from a finished build (build.sh --all): the whole book, every part, the site.
#   docs/textbook/scripts/release-files.sh <version> <output folder>     SITE overrides the folder of the build
set -euo pipefail
VERSION="${1:?version}"
OUT="${2:?output folder}"
SITE="${SITE:-$(cd "$(dirname "$0")/.." && pwd)/build/site}"
PDFS="$SITE/hephaestus/ru/_exports"
NAME="hephaestus-textbook-ru-$VERSION"
[ -s "$PDFS/index.pdf" ] || { echo "no book in $PDFS: run build.sh --all first" >&2; exit 1; }
# Assembler once failed without a word: every part of the navigation must have its PDF
expected=$(grep -c '^\* ' "${NAV:-$(cd "$(dirname "$0")/.." && pwd)/ru/modules/ROOT/nav.adoc}")
found=$(find "$PDFS" -name 'part-*.pdf' -size +0 | wc -l)
[ "$found" -eq "$expected" ] || { echo "$found PDFs of parts, the navigation has $expected parts" >&2; exit 1; }
mkdir -p "$OUT"
cp "$PDFS/index.pdf" "$OUT/$NAME.pdf"
parts=0
for pdf in "$PDFS"/part-*.pdf; do
    [ -s "$pdf" ] || { echo "empty: $pdf" >&2; exit 1; }
    cp "$pdf" "$OUT/$NAME-$(basename "$pdf")"
    parts=$((parts + 1))
done
# The PDFs are beside the archive, not in it
tar -czf "$OUT/$NAME-site.tar.gz" --exclude='*/_exports' -C "$(dirname "$SITE")" "$(basename "$SITE")"
echo "ok    $NAME: the book, $parts parts, the site"
