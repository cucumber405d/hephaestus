#!/usr/bin/env python3
"""Estimates what every subproject would cost a human team: net hours and working days from start to merge.

This is an estimate by a formula, not a measurement: the rates in effort.json are assumptions, and changing one line
there recalculates the table. Lines that an earlier subproject already had are not counted twice.

Usage: effort.py            print the table
       effort.py --write    also put it between the markers of ../estimation.md
"""
import json
import pathlib
import re
import subprocess
import sys

HERE = pathlib.Path(__file__).resolve().parent
ROOT = HERE.parents[2]
PAGE = HERE.parent / "estimation.md"
CONFIG_SUFFIXES = (".yaml", ".yml", ".sql", ".proto", ".avsc", ".xml", ".properties", ".toml")


def kind(path):
    """The kind of a file, or None for a file that nobody writes by hand or that is a plan."""
    if "/superpowers/" in path or "/target/" in path or path.endswith("mvnw"):
        return None
    if path.endswith(".java"):
        return "java" if "/src/main/" in path else "test"
    if path.endswith(".feature"):
        return "test"
    if path.endswith(CONFIG_SUFFIXES) or "Dockerfile" in path:
        return "config"
    if path.endswith((".sh", ".py", ".js", ".ts", ".tsx")):
        return "script"
    return "docs" if path.endswith(".md") else None


def fresh_lines(text, seen):
    """How many lines are not in `seen`; blank lines, lone brackets, imports and package lines never count."""
    count = 0
    for line in text.splitlines():
        line = line.strip()
        if len(line) < 4 or line.startswith(("import ", "package ")) or line in seen:
            continue
        count += 1
    return count


def net_hours(lines, topic, rates):
    return topic + sum(count / rates[name] for name, count in lines.items())


def working_days(hours, team):
    """From start to merge: the work of the team plus the time a change waits for reviews and answers."""
    work = hours / (team["people"] * team["net_hours_per_day"])
    return max(team["minimum_days"], round(work * team["waiting_factor"]))


def git(*args):
    return subprocess.run(["git", "-C", str(ROOT), *args], capture_output=True, text=True, check=True).stdout


def rounded(hours):
    return int(round(hours / 10) * 10)


def row(name, size, hours, config):
    low, high = config["range"]
    return name, size, rounded(hours * low), rounded(hours), rounded(hours * high), working_days(hours, config["team"])


def rows(config):
    files = git("ls-files").splitlines()
    seen = {}
    topics = [(next(f.split("/")[0] for f in files if re.match(number + "-", f)), topic)
              for number, topic in sorted(config["topic_hours"].items())]
    for name, topic in topics + [("platform", config["platform_hours"])]:
        lines, own = dict.fromkeys(config["lines_per_hour"], 0), []
        for path in files:
            group = kind(path) if path.startswith(name + "/") else None
            if not group:
                continue
            text = (ROOT / path).read_text(encoding="utf-8", errors="replace")
            lines[group] += fresh_lines(text, seen.get(group, set()))
            own.append((group, text))
        for group, text in own:
            seen.setdefault(group, set()).update(line.strip() for line in text.splitlines())
        hours = net_hours(lines, topic, config["lines_per_hour"])
        yield row(name, sum(lines.values()), hours, config)
    pages = [ROOT / f for f in files if f.startswith("docs/textbook/ru/") and f.endswith(".adoc")
             and "/reference/" not in f]  # generated pages
    words = sum(len(page.read_text(encoding="utf-8").split()) for page in pages)
    book = config["book"]
    yield row(f"учебник, {round(words / 1000)} тыс. слов", 0, book["topic_hours"] + words / book["words_per_hour"], config)


def table(result):
    out = ["| Подпроект | Новых строк | Часы: от | скорее всего | до | Рабочих дней до слияния |", "|---|---:|---:|---:|---:|---:|"]
    out += [f"| {name} | {size} | {low} | **{likely}** | {high} | {days} |"
            for name, size, low, likely, high, days in result]
    total = [sum(row[i] for row in result) for i in range(1, 6)]
    out.append(f"| **Всего** | {total[0]} | {total[1]} | **{total[2]}** | {total[3]} | {total[4]} |")
    return "\n".join(out)


def main():
    text = table(list(rows(json.loads((HERE / "effort.json").read_text()))))
    print(text)
    if "--write" in sys.argv:
        page = PAGE.read_text(encoding="utf-8")
        page = re.sub(r"(<!-- effort:start -->\n).*?(<!-- effort:end -->)", lambda m: m[1] + text + "\n" + m[2], page,
                      flags=re.S)
        PAGE.write_text(page, encoding="utf-8")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")   # redirected output on Windows is cp1252 otherwise
    main()
