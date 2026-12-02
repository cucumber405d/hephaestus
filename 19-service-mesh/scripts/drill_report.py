#!/usr/bin/env python3
"""Markdown table of the 19 drills from the raw CSV that drill.sh writes (one row per run).

    drill_report.py <raw.csv>

A run that did not complete keeps its row: numbers become a dash and the status says why. Zero is printed as 0,
never left blank, so "the mesh made no retries" is visible.
"""
import csv
import sys

COLUMNS = [
    ("scenario", "scenario", str),
    ("app", "app", str),
    ("mesh", "mesh", str),
    ("faults", "faults", str),
    ("orders ok", "orders_ok", "int"),
    ("errors", "errors_pct", "pct"),
    ("p99", "p99_ms", "ms"),
    ("reached Inventory", "inventory_received", "int"),
    ("mesh retries", "mesh_retries", "int"),
    ("ejections", "ejections", "int"),
    ("v1 / v2", "split", str),
    ("status", "status", str),
]
DASH = "—"


def cell(value, kind):
    value = (value or "").strip()
    if value == "":
        return DASH
    if kind == "int":
        return str(int(float(value)))
    if kind == "pct":
        return f"{float(value):.1f} %"
    if kind == "ms":
        return f"{float(value):.1f} ms"
    return value


def main(path):
    sys.stdout.reconfigure(encoding="utf-8", newline="\n")
    with open(path, newline="", encoding="utf-8") as f:
        rows = list(csv.DictReader(f))
    print("| " + " | ".join(title for title, _, _ in COLUMNS) + " |")
    print("|" + "---|" * len(COLUMNS))
    for row in rows:
        print("| " + " | ".join(cell(row.get(key), kind) for _, key, kind in COLUMNS) + " |")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit("usage: drill_report.py <raw.csv>")
    main(sys.argv[1])
