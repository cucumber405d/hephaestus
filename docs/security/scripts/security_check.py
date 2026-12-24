"""Checks threat-model.md and asvs-l1.md: python3 security_check.py <docs/security directory> <list of ASVS numbers>

Reported are: a relative link to nothing; a link [Class.method](file) whose file has no such method; a covered threat or a
met requirement without a link to code and to a test; an accepted or open threat or a requirement not met without a
reason; an unknown status; a threat number twice; an ASVS number twice, missing or not of the level.

Not reported: whether the test really proves the row. That is for the reader; the script keeps the evidence reachable.
"""

import re
import sys
from collections import Counter
from pathlib import Path

LINK = re.compile(r"\[([^\]]*)\]\(([^)\s]+)\)")
METHOD = re.compile(r"\w+\.([a-z]\w+)")
TEST_PATH = re.compile(r"/src/test/|/e2e/|/scripts/test/|/scripts/e2e\.sh$")
ASVS_NUMBER = re.compile(r"\bV\d+\.\d+\.\d+\b")
THREAT_NUMBER = re.compile(r"[STRIDE]\d+")


def rows(text, columns):
    """The table rows with that many cells, without the separator."""
    for line in text.splitlines():
        cells = [cell.strip() for cell in line.strip().strip("|").split("|")]
        if line.startswith("|") and len(cells) == columns and not set(line) <= set("|-: "):
            yield cells


def links(cell):
    return [target for _, target in LINK.findall(cell)]


def evidence(label, state, code, test):
    if not links(code):
        yield f"{label}: {state}, but names no code"
    if not any(TEST_PATH.search(target) for target in links(test)):
        yield f"{label}: {state}, but names no test"


def check_links(file):
    for text, target in LINK.findall(file.read_text("utf-8")):
        if re.match(r"\w+:|#", target):
            continue
        path = file.parent / target.partition("#")[0]
        if not path.exists():
            yield f"{file.name}: broken link {target}"
        elif TEST_PATH.search(path.as_posix()) and (method := METHOD.fullmatch(text)):
            if not re.search(rf"\bvoid {method.group(1)}\(", path.read_text("utf-8")):
                yield f"{file.name}: {path.name} has no test {method.group(1)}"


def check_threats(file):
    table = [row for row in rows(file.read_text("utf-8"), 7) if THREAT_NUMBER.fullmatch(row[0])]
    if not table:
        yield f"{file.name}: no table of threats"
    for number, count in Counter(row[0] for row in table).items():
        if count > 1:
            yield f"{number}: listed {count} times"
    for number, _, _, _, code, test, status in table:
        state, _, reason = status.partition(":")
        if state == "закрыта":
            yield from evidence(number, "covered", code, test)
        elif state not in ("принята", "открыта"):
            yield f"{number}: unknown status '{status}'"
        elif not reason.strip():
            yield f"{number}: accepted or open, but gives no reason"


def check_asvs(file, level):
    text = file.read_text("utf-8")
    table = [row for row in rows(text, 7) if ASVS_NUMBER.fullmatch(row[0])]
    for number, _, _, status, code, test, remark in table:
        if status == "выполнено":
            yield from evidence(number, "met", code, test)
        elif status != "не выполнено":
            yield f"{number}: unknown status '{status}'"
        elif not remark:
            yield f"{number}: not met, but gives no reason"
    # not applicable: the list items after the heading, the numbers before the dash
    _, _, rest = text.partition("## Не относится")
    skipped = [n for item in re.findall(r"^- (.+?) — \S", rest, re.M) for n in ASVS_NUMBER.findall(item)]
    count = Counter([row[0] for row in table] + skipped)
    yield from (f"{number}: listed {n} times" for number, n in count.items() if n > 1)
    yield from (f"{number}: missing" for number in level if number not in count)
    yield from (f"{number}: no requirement of this level" for number in count if number not in level)
    states = Counter(row[3] for row in table)
    print(f"      ASVS: {states['выполнено']} met, {states['не выполнено']} not met, {len(skipped)} not applicable")


def main():
    directory, level = Path(sys.argv[1]), ASVS_NUMBER.findall(Path(sys.argv[2]).read_text("utf-8"))
    threats, asvs = directory / "threat-model.md", directory / "asvs-l1.md"
    problems = [*check_links(threats), *check_links(asvs), *check_threats(threats), *check_asvs(asvs, level)]
    for problem in problems:
        print(f"FAIL  {problem}")
    if not problems:
        print("ok    threat model and ASVS list: links, tests, reasons and numbers")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
