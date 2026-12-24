"""Compares the ADR files with their registry README.md: python3 adr_check.py <docs/adr directory>

Reported are: an ADR file without a row and a row without a file; a gap, a duplicate or a wrong order of the numbers; a
number that differs between file name, heading and row; an unknown status, or one that differs between file and row;
a missing front matter field; a superseded ADR whose successor is missing or does not name it; a broken relative link.

Not reported: a title in the registry may be shorter than the heading of the file, so only the link is compared.
"""

import re
import sys
from pathlib import Path

# From before ADR-0000 (2026-11-19): an old template and a decision of the root scaffold. They reuse the numbers 0000 and
# 0001, have their own format and no row (chapter 2.2 of the textbook tells why)
HISTORICAL = {"0000-template.md", "0001-parent-inherits-spring-boot-starter-parent.md"}
# Written with a list instead of front matter; accepted ADRs are not rewritten
LIST_HEADER = {"0038-bdd-e2e-cucumber.md"}

FIELDS = ("status", "date", "decision-makers", "scope")
STATUS = re.compile(r"proposed|accepted|rejected|deprecated|superseded by ADR-(\d{4})")
ROW = re.compile(r"^\| \[(\d{4})\]\(([^)]+)\) \| ([^|]+) \| ([^|]+) \| ([^|]+) \|$", re.M)
ROW_START = re.compile(r"^\| *\[?\d{4}\b", re.M)
SUPERSEDED_IN_ROW = re.compile(r"superseded by \[(\d{4})\]\((\1-[^)]+)\)")
CODE = re.compile(r"^```.*?^```|`[^`\n]*`", re.M | re.S)
LINK = re.compile(r"\]\(([^)\s]+)\)")


def header(name, text):
    """The fields before the first section: YAML front matter, or the list "- Статус: accepted" of ADR-0038."""
    if name in LIST_HEADER:
        found = re.search(r"^- Статус: (.+)$", text, re.M)
        return {"status": found.group(1)} if found else {}
    front = re.match(r"---\n(.*?)\n---\n", text, re.S)
    lines = front.group(1).splitlines() if front else []
    return {key.strip(): value.strip() for key, _, value in (line.partition(":") for line in lines) if value.strip()}


def check(directory):
    problems = []
    registry = (directory / "README.md").read_text("utf-8")
    files = {f.name: f.read_text("utf-8") for f in sorted(directory.glob("[0-9]" * 4 + "-*.md"))}
    adrs = {name: text for name, text in files.items() if name not in HISTORICAL}
    rows = ROW.findall(registry)
    if len(rows) != len(ROW_START.findall(registry)):
        problems.append("README.md: a row does not have the form | [NNNN](file) | title | status | scope |")

    for label, numbers in (("files", [n[:4] for n in adrs]), ("README.md", [r[0] for r in rows])):
        expected = [f"{i:04}" for i in range(len(numbers))]
        if numbers != expected:
            wrong = next(n for n, e in zip(numbers, expected) if n != e)
            problems.append(f"{label}: numbers must run without gaps and duplicates, first wrong one: {wrong}")

    listed = {target: (number, status.strip()) for number, target, _, status, _ in rows}
    problems += [f"{name}: no row in README.md" for name in adrs if name not in listed]
    problems += [f"README.md: {target} does not exist" for target in listed if target not in adrs]

    for name, text in adrs.items():
        fields = header(name, text)
        status = fields.get("status", "")
        for field in FIELDS:
            if field not in fields and name not in LIST_HEADER:
                problems.append(f"{name}: no {field} in the front matter")
        if not re.search(rf"^# ADR-{name[:4]}: \S", text, re.M):
            problems.append(f"{name}: the heading must start with ADR-{name[:4]}:")
        known = STATUS.fullmatch(status)
        if status and not known:
            problems.append(f"{name}: unknown status {status}")
        # tag::status[]
        if name in listed:
            number, row_status = listed[name]
            if number != name[:4]:
                problems.append(f"README.md: [{number}] links to {name}")
            plain = SUPERSEDED_IN_ROW.sub(r"superseded by ADR-\1", row_status)
            if plain != status:
                problems.append(f"{name}: status {status or 'missing'}, in README.md {row_status}")
        if known and known.group(1):
            successor = next((n for n in adrs if n.startswith(known.group(1))), None)
            if not successor:
                problems.append(f"{name}: its successor ADR-{known.group(1)} does not exist")
            elif name not in adrs[successor]:
                problems.append(f"{successor}: does not link to {name}, which it supersedes")
        # end::status[]

    for name, text in {**adrs, "README.md": registry}.items():
        for link in LINK.findall(CODE.sub("", text)):
            path = link.split("#")[0]
            if path and not re.match(r"[a-z]+:", path) and not (directory / path).exists():
                problems.append(f"{name}: broken link {link}")
    return problems, len(adrs)


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    problems, count = check(Path(sys.argv[1]))
    for problem in problems:
        print(f"FAIL  {problem}")
    if problems:
        print(f"ADR FAIL: {len(problems)} problem(s)")
        return 1
    print(f"ok    {count} ADRs match the registry, numbers without gaps, links resolve")
    return 0


if __name__ == "__main__":
    sys.exit(main())
