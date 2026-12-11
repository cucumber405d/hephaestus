#!/usr/bin/env python3
"""Markdown table of the 23 drill from the k6 logs drill.sh writes: k6-<provider>-<up|down>.log in one directory.

    drill_report.py <dir>

A missing or summary-less log keeps its row with dashes. A run without unexpected answers has no "unexpected"
metric at all (k6 omits counters that never counted): shown as 0.
"""
import json
import os
import re
import sys

ROWS = [("in-process", "up"), ("in-process", "down"), ("rpc", "up"), ("rpc", "down")]
KEY = re.compile(r"^precheck\{customer:(c-\d+),v:(on|off|none)\}$")
DASH = "—"
HEADER = """# 23 drill: flagd provider in-process vs RPC

Orders through the Gateway at 20/s from k6, 100 customers, stock precheck at 50 %. "down": flagd stopped before the
run. Unexpected answers: anything but the 409 of the out-of-stock order.

| Provider | flagd | p50 | p99 | Unexpected answers | Customers in precheck |
|---|---|---|---|---|---|"""


def metrics(path):
    if not os.path.exists(path):
        return None
    with open(path, encoding="utf-8") as f:
        for line in f:
            if line.startswith("SUMMARY "):
                return json.loads(line[len("SUMMARY "):])
    return None


def share(m):
    seen = {}
    for name, metric in m.items():
        k = KEY.match(name)
        if k and metric.get("values", {}).get("count", 0) > 0:
            seen.setdefault(k.group(1), set()).add(k.group(2))
    if not seen:
        return DASH
    return f"{round(100 * sum(1 for v in seen.values() if 'on' in v) / len(seen))} %"


def row(directory, provider, flagd):
    m = metrics(os.path.join(directory, f"k6-{provider}-{flagd}.log"))
    if m is None:
        return f"| {provider} | {flagd} | {DASH} | {DASH} | {DASH} | {DASH} |"
    duration = m.get("http_req_duration", {}).get("values", {})
    p50 = f"{duration['p(50)']:.1f} ms" if "p(50)" in duration else DASH
    p99 = f"{duration['p(99)']:.1f} ms" if "p(99)" in duration else DASH
    unexpected = int(m.get("unexpected", {}).get("values", {}).get("count", 0))
    return f"| {provider} | {flagd} | {p50} | {p99} | {unexpected} | {share(m)} |"


def main(argv):
    print(HEADER)
    for provider, flagd in ROWS:
        print(row(argv[1], provider, flagd))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
