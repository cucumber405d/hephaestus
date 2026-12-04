#!/usr/bin/env python3
"""Markdown table of the 21 drills from the raw CSV that drill.sh writes (one row per measured fact).

    drill_report.py <raw.csv>

Columns: scenario, metric, value, unit (s, ms, pct or empty), note. A value that is not a number (admitted, denied)
is printed as it is; a missing value is a dash and the note says why.
"""
import csv
import sys

SCENARIOS = {"1": "1 admission", "2": "2 secret rotation", "3": "3 certificate renewal"}
DASH = "—"


def cell(value, unit):
    value = (value or "").strip()
    if value == "":
        return DASH
    try:
        number = float(value)
    except ValueError:
        return value
    if unit == "s":
        return f"{int(number)} s"
    if unit == "ms":
        return f"{int(number)} ms"
    if unit == "pct":
        return f"{number:.1f} %"
    return str(int(number)) if number.is_integer() else value


def main(path):
    with open(path, newline="", encoding="utf-8") as f:
        rows = list(csv.DictReader(f))
    lines = ["| scenario | metric | value | note |", "|---|---|---|---|"]
    for scenario, title in SCENARIOS.items():
        for r in (r for r in rows if r["scenario"] == scenario):
            lines.append(f"| {title} | {r['metric']} | {cell(r['value'], r['unit'])} | {r['note']} |")
    sys.stdout.reconfigure(encoding="utf-8")
    print("\n".join(lines))


if __name__ == "__main__":
    main(sys.argv[1])
