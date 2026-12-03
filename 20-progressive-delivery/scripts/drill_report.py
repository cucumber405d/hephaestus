#!/usr/bin/env python3
"""Markdown table of the 20 drills from the raw CSV that drill.sh writes (one row per measured metric).

    drill_report.py <raw.csv>

Columns of the CSV: scenario, metric, value, unit (s, pct, x or empty), note. A metric that could not be measured
keeps its row with a dash and the note says why. Scenario 2 gets three computed rows: the Inventory error rate in the
canary window, the error rate with every pod faulted for as long, and the blast radius (canary 5xx / all-pods 5xx).
"""
import csv
import sys

SCENARIOS = {"1": "1 good release", "2": "2 bad release", "3": "3 blue-green", "4": "4 budget burn"}
DASH = "—"


def cell(value, unit):
    value = (value or "").strip()
    if value == "":
        return DASH
    if unit == "s":
        return f"{int(float(value))} s"
    if unit == "pct":
        return f"{float(value):.1f} %"
    if unit == "x":
        return f"{float(value):.1f}×"
    return str(int(float(value))) if float(value).is_integer() else value


def number(rows, metric):
    for row in rows:
        if row["metric"] == metric and (row["value"] or "").strip():
            return float(row["value"])
    return None


def computed(rows):
    """The blast-radius rows of scenario 2, or nothing when a count is missing."""
    canary_5xx, canary_all = number(rows, "inventory 5xx"), number(rows, "inventory requests")
    all_5xx = number(rows, "inventory 5xx (all pods faulted)")
    all_all = number(rows, "inventory requests (all pods faulted)")
    if None in (canary_5xx, canary_all, all_5xx, all_all) or not canary_all or not all_all or not all_5xx:
        return []
    return [
        ("error rate, canary", f"{100 * canary_5xx / canary_all:.1f} %"),
        ("error rate, all pods faulted", f"{100 * all_5xx / all_all:.1f} %"),
        ("blast radius (canary 5xx / all-pods 5xx)", f"{100 * canary_5xx / all_5xx:.1f} %"),
    ]


def main(path):
    with open(path, newline="", encoding="utf-8") as f:
        rows = list(csv.DictReader(f))
    lines = ["| scenario | metric | value | note |", "|---|---|---|---|"]
    for scenario, title in SCENARIOS.items():
        mine = [r for r in rows if r["scenario"] == scenario]
        for r in mine:
            lines.append(f"| {title} | {r['metric']} | {cell(r['value'], r['unit'])} | {r['note']} |")
        if scenario == "2":
            lines += [f"| {title} | {metric} | {value} | computed |" for metric, value in computed(mine)]
    sys.stdout.reconfigure(encoding="utf-8")
    print("\n".join(lines))


if __name__ == "__main__":
    main(sys.argv[1])
