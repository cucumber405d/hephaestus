#!/usr/bin/env python3
"""Markdown table of the incident drill from the raw CSV of incident.sh: one row per incident.

    incident_report.py <raw.csv>

Columns of the CSV: cause, event, seconds (since the break, empty when it did not happen), note. Exit 1 when an incident
was not brought to an end or the diagnosis named another cause.
"""
import csv
import sys

EVENTS = ["page", "diagnosis", "mitigation", "recovered", "resolved"]
TITLES = ["алерт", "диагноз", "меры приняты", "сервис отвечает", "алерт погас"]


def main(path):
    with open(path, newline="", encoding="utf-8") as f:
        rows = list(csv.DictReader(f))
    print("| Причина | " + " | ".join(TITLES) + " | что сказал диагноз |")
    print("|---" * (len(EVENTS) + 2) + "|")
    good = bool(rows)
    for cause in dict.fromkeys(row["cause"] for row in rows):
        found = {row["event"]: row for row in rows if row["cause"] == cause}
        cells = [f"{found[e]['seconds']} s" if e in found and found[e]["seconds"] else "—" for e in EVENTS]
        named = found.get("diagnosis", {}).get("note", "")
        print(f"| {cause} | " + " | ".join(cells) + f" | {named or '—'} |")
        good = good and all(found.get(e, {}).get("seconds") for e in ("page", "recovered", "resolved"))
        good = good and (named.startswith(cause) or named == "named correctly")
    return 0 if good else 1


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main(sys.argv[1]))
