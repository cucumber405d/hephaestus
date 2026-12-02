#!/usr/bin/env python3
"""Summary of a JFR recording printed with "jfr print --json --events
jdk.GarbageCollection,jdk.ExecutionSample,jdk.ObjectAllocationSample <file>".

Usage: jfr_summary.py <events.json> [label]   -> markdown on stdout
GC pauses (count, p50, max, total of sumOfPauses), the 10 hottest methods (top frame of the execution samples) and
the 10 classes allocated most (sum of the allocation samples' weight).
"""
import json
import re
import statistics
import sys
from collections import Counter

DURATION = re.compile(r"^PT(?:(\d+)H)?(?:(\d+)M)?(?:([\d.]+)S)?$")


def millis(iso):
    """ISO-8601 duration as JFR prints it (PT0.001234S, PT1M2.5S) in milliseconds."""
    match = DURATION.match(iso or "")
    if not match:
        return 0.0
    hours, minutes, seconds = (float(g) if g else 0.0 for g in match.groups())
    return (hours * 3600 + minutes * 60 + seconds) * 1000


def frame(event):
    frames = (event["values"].get("stackTrace") or {}).get("frames") or []
    if not frames:
        return "<no stack>"
    method = frames[0]["method"]
    return f'{method["type"]["name"]}.{method["name"]}'


def main(path, label):
    events = json.load(open(path, encoding="utf-8"))["recording"]["events"]
    pauses = [millis(e["values"]["sumOfPauses"]) for e in events if e["type"] == "jdk.GarbageCollection"]
    hot = Counter(frame(e) for e in events if e["type"] == "jdk.ExecutionSample")
    alloc = Counter()
    for e in events:
        if e["type"] == "jdk.ObjectAllocationSample":
            alloc[e["values"]["objectClass"]["name"]] += e["values"]["weight"]
    out = [f"## JFR: {label}", ""]
    if pauses:
        out.append(
            f"GC: {len(pauses)} collections, pause p50 {statistics.median(pauses):.2f} ms, "
            f"max {max(pauses):.2f} ms, total {sum(pauses):.1f} ms"
        )
    else:
        out.append("GC: no collections recorded")
    samples = sum(hot.values())
    out += ["", "| hot method (top frame) | samples | share |", "|---|---|---|"]
    for name, count in hot.most_common(10):
        out.append(f"| `{name}` | {count} | {100 * count / samples:.0f}% |")
    out += ["", "| allocated class | MiB (sampled weight) |", "|---|---|"]
    for name, weight in alloc.most_common(10):
        out.append(f"| `{name}` | {weight / 1048576:.1f} |")
    print("\n".join(out))


if __name__ == "__main__":
    # Windows consoles default to cp1252: the report has characters it lacks (⚠, –)
    sys.stdout.reconfigure(encoding="utf-8")
    main(sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else sys.argv[1])
