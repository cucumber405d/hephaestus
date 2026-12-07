#!/usr/bin/env python3
"""Render the monorepo quality report: Maven logs of `-Pquality` builds (one `<subproject>.log` each) -> Markdown.

Findings are compiler diagnostics tagged with an Error Prone check name (`[CheckName]`, upper camel case); javac's own
lint categories (`[deprecation]`, lower case) are not counted. NullAway is reported apart from the other checks.
Duplicates (javac repeats errors in the build summary) are counted once per file, position and check.
    python3 22-quality-gates/scripts/report.py <log-dir>
"""
import re
import sys
from collections import Counter
from pathlib import Path

FINDING = re.compile(r"^\[(?:WARNING|ERROR)\] (?P<pos>\S+\.java:\[\d+,\d+\]) \[(?P<check>[A-Z][A-Za-z0-9]+)\] ")


def scan(log: Path) -> tuple[bool, Counter]:
    seen, checks, ok = set(), Counter(), False
    for line in log.read_text(encoding="utf-8", errors="replace").splitlines():
        if "BUILD SUCCESS" in line:
            ok = True
        m = FINDING.match(line)
        if m and (m["pos"], m["check"]) not in seen:
            seen.add((m["pos"], m["check"]))
            checks[m["check"]] += 1
    return ok, checks


def top(checks: Counter) -> str:
    ranked = sorted(checks.items(), key=lambda kv: (-kv[1], kv[0]))[:3]
    return ", ".join(f"{name} {count}" for name, count in ranked)


def main(log_dir: str) -> None:
    rows, total, failed = [], Counter(), 0
    for log in sorted(Path(log_dir).glob("*.log")):
        ok, checks = scan(log)
        failed += not ok
        nullaway = checks.pop("NullAway", 0)
        total["NullAway"] += nullaway
        total.update(checks)
        rows.append(f"| {log.stem} | {'ok' if ok else 'FAILED'} | {nullaway} | {sum(checks.values())} | {top(checks)}".rstrip() + " |")
    nullaway = total.pop("NullAway", 0)
    print("| Subproject | Build | NullAway | Error Prone | Top Error Prone checks |")
    print("|---|---|---:|---:|---|")
    print("\n".join(rows))
    print(f"| **Total** | {failed} failed | {nullaway} | {sum(total.values())} | {top(total)}".rstrip() + " |")


if __name__ == "__main__":
    main(sys.argv[1])
