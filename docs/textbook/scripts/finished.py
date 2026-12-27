#!/usr/bin/env python3
"""The book speaks to its reader, not about the work on the book.

Every chapter is held against every kind of working note: a gap ("not yet"), who decided or wrote it, the diary of our
mistakes, dates and pull requests of this repository, working files, hints and boxes with lists of files (their place
is the appendix, reference/code.adoc), reports of a check. One hit fails the build.

  finished.py [pages directory]   prints the matrix chapter x kind and every hit; exit code 1 if there is one
"""
import re
import sys
from pathlib import Path

KINDS = {
    "gap": r"пока нет в|^\.Пробел|\bпока нет\b(?=[.,;:]|$)|ещё не (?:сделан|запуска|прогоня|было\.)|это ещё не|этого пока|"
           r"текст главы — в работе|это\s+записанный долг|на учебном стенде он отложен|не сделано\)",
    "people": r"\bdmitry\b|ии-агент|од(?:ин|ним|ному|ного) автор|(?:составлен|восстановлен)\w* задним|черновик агента",
    "diary": r"перв(?:ая|ой) верси[яи] (?:\{|правил|вывода|хранила|звала|возвращала|отменяла|распечатывала)|первая редакция|"
             r"ревью (?:это )?(?:нашло|опровергло)|первый прогон|сначала показалось|учени[ея] \d+ нашло|мы наступили",
    "dates": r"\b\d{1,2} (?:ноября|декабря) 2026|\bPR #\d|на момент (?:перевода|решения)|волн\w+ (?:подпроектов|исправлений)",
    "kitchen": r"docs/superpowers|claude\.md|docs/follow-ups\.md",
    "hint": r"^\[TIP\]|^\.В \{hephaestus\}|^\.Есть в \{hephaestus\}|что добавить в|почему этого нет в \{|следующий шаг, в \{|"
            r"названы?\s+честно|записан\w* честно|записаны, но не сделаны|для собеседования полезно|нужна учебнику",
    "report": r"при проверке вышло|вывод ниже настоящий|проверено мной|это сверено",
}
# Places where the words belong to the subject itself: (page, kind) -> why
ALLOWED = {
    ("intro/index.adoc", "people"): "the poem that opens the book is signed by its two authors",
    ("intro/author.adoc", "people"): "the page about the author names him and the tools",
    ("intro/this-book.adoc", "people"): "the page on how the book is made says the same in one sentence",
    ("improve/tech-debt.adoc", "kitchen"): "the list of postponed work is the example of the chapter",
    ("design/architecture-as-code.adoc", "kitchen"): "the arc42 table names the document of each section",
    ("discover/business-goals.adoc", "kitchen"): "the vision is quoted from the root specification",
    ("discover/backlog.adoc", "kitchen"): "the Definition of Done is quoted from the root specification",
    ("design/patterns.adoc", "kitchen"): "links to the decision in the root specification",
}


def text_lines(source):
    """Prose only: listings and comments may say whatever the code says."""
    fence = None
    for number, line in enumerate(source.splitlines(), 1):
        if re.fullmatch(r"-{4,}|\.{4,}", line):
            fence = None if fence == line else fence or line
            continue
        if fence and not line.startswith("include::"):
            continue
        if not line.startswith("//"):
            yield number, line


def hits(pages):
    found = []
    for page in sorted(pages.rglob("*.adoc")):
        name = page.relative_to(pages).as_posix()
        if name.startswith("reference/"):
            continue
        # A phrase may break across two lines, so each line is read together with the next one
        lines = list(text_lines(page.read_text(encoding="utf-8")))
        for i, (number, line) in enumerate(lines):
            after = lines[i + 1][1].strip() if i + 1 < len(lines) and lines[i + 1][0] == number + 1 else ""
            joined = f"{line} {after}".rstrip()
            for kind, pattern in KINDS.items():
                if (name, kind) in ALLOWED:
                    continue
                for match in re.finditer(pattern, joined, re.IGNORECASE):
                    if match.start() < len(line):
                        found.append((name, number, kind, match.group(0)))
    return found


def main():
    default = Path(__file__).resolve().parent.parent / "ru/modules/ROOT/pages"
    pages = Path(sys.argv[1]) if len(sys.argv) > 1 else default
    found = hits(pages)
    chapters = sum(1 for p in pages.rglob("*.adoc") if "reference" not in p.relative_to(pages).parts)
    for name, number, kind, words in found:
        print(f"FAIL  {name}:{number}: {kind}: {words}")
    if found:
        return 1
    print(f"ok    finished: {chapters} pages x {len(KINDS)} kinds of working notes, no hit")
    return 0


if __name__ == "__main__":
    sys.exit(main())
