#!/usr/bin/env python3
"""Seconds from creation to Ready of the pods a scale-out added.

Usage: scale_report.py <pods.json> <scaled-at RFC 3339>   (pods.json: kubectl get pods -o json)
Prints one line per pod created at or after the scale-out: "<pod> <seconds>", sorted by seconds.
"""
import json
import sys
from datetime import datetime


def ts(value):
    return datetime.fromisoformat(value.replace("Z", "+00:00"))


def main(path, scaled_at):
    since = ts(scaled_at)
    pods = json.load(open(path, encoding="utf-8"))["items"]
    result = []
    for pod in pods:
        created = ts(pod["metadata"]["creationTimestamp"])
        if created < since:
            continue
        ready = next(
            (c for c in pod["status"].get("conditions", []) if c["type"] == "Ready" and c["status"] == "True"), None
        )
        seconds = (ts(ready["lastTransitionTime"]) - created).total_seconds() if ready else None
        result.append((pod["metadata"]["name"], seconds))
    for name, seconds in sorted(result, key=lambda r: (r[1] is None, r[1] or 0)):
        print(f"{name} {'not-ready' if seconds is None else f'{seconds:.0f}'}")


if __name__ == "__main__":
    # Windows consoles default to cp1252: the report has characters it lacks (⚠, –)
    sys.stdout.reconfigure(encoding="utf-8")
    main(sys.argv[1], sys.argv[2])
