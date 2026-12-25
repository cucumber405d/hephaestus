#!/usr/bin/env python3
"""Reads what triage.sh collected (JSON on stdin) and says which section of the runbook applies.

    {"database": {"ready": 1, "wanted": 1}, "release_age_s": 7200,
     "pods": [{"name": "inventory-1", "ready": true, "before": "<prometheus text>", "after": "<prometheus text>"}]}

Prints one line per finding and ends with "verdict: database | pod <names> | release | few | healthy | unknown".
"""
import json
import re
import sys

SICK_SHARE = 0.02          # below the 3 % that wake somebody up (burn rate 6 of a 0.5 % budget)
SICK_ERRORS = 2            # one error may be chance
MIN_REQUESTS = 5           # fewer answers than this say nothing
FRESH_RELEASE_S = 3600     # a release younger than an hour is the first suspect
METRIC = re.compile(r"^http_server_requests_seconds_count\{(?P<labels>.*)\}\s+(?P<value>\S+)")


def answers(text):
    """(all, 5xx) answers of the API since the pod started; actuator calls do not count."""
    total = bad = 0.0
    for line in text.splitlines():
        match = METRIC.match(line)
        if not match or 'uri="/actuator' in match["labels"]:
            continue
        value = float(match["value"])
        total += value
        if re.search(r'status="5\d\d"', match["labels"]):
            bad += value
    return total, bad


def verdict(data):
    lines, sick, clean, silent, errors_seen = [], [], [], [], 0
    database = data["database"]
    lines.append(f"database: {database['ready']} of {database['wanted']} instances ready")
    for pod in data["pods"]:
        (all0, bad0), (all1, bad1) = answers(pod["before"]), answers(pod["after"])
        requests, errors = all1 - all0, bad1 - bad0
        state = "ready" if pod["ready"] else "NOT ready"
        # a sample that was lost, or a restart in between: the counters of a whole life must not pass for a few seconds
        if not pod["before"] or not pod["after"] or requests < 0 or errors < 0:
            lines.append(f"pod {pod['name']}: {state}, no data")
            silent.append(pod["name"])
            continue
        share = errors / requests if requests else 0.0
        errors_seen += errors
        lines.append(f"pod {pod['name']}: {state}, {requests:.0f} answers, {100 * share:.1f} % of them 5xx")
        if requests < MIN_REQUESTS:
            silent.append(pod["name"])
        elif share >= SICK_SHARE and errors >= SICK_ERRORS:
            sick.append(pod["name"])
        elif errors == 0:
            clean.append(pod["name"])
    lines.append(f"release: {data['release_age_s'] // 60} minutes old")

    if database["ready"] < database["wanted"]:
        result = "database"
    elif not data["pods"] or silent or not all(pod["ready"] for pod in data["pods"]):
        result = "unknown"
    elif sick and clean:
        result = "pod " + " ".join(sick)
    elif sick:
        result = "release" if data["release_age_s"] < FRESH_RELEASE_S else "unknown"
    else:
        result = "few" if errors_seen else "healthy"
    return lines + [f"verdict: {result}"]


if __name__ == "__main__":
    print("\n".join(verdict(json.load(sys.stdin))))
