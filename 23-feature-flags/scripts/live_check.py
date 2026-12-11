"""Checks one rollout step from the k6 summary of scripts/load.js.

    live_check.py PERCENT SUMMARY_FILE

Passes when every customer was seen, no customer got both "on" and "off" (sticky), no answer lacked the header,
and the share of customers in the precheck is within 5 percentage points of PERCENT. Prints the share.
"""

import json
import re
import sys

KEY = re.compile(r"^precheck\{customer:(c-\d+),v:(on|off|none)\}$")


def check(percent, metrics, customers=100):
    seen = {}
    for name, metric in metrics.items():
        m = KEY.match(name)
        if m and metric.get("values", {}).get("count", 0) > 0:
            seen.setdefault(m.group(1), set()).add(m.group(2))
    problems = []
    if len(seen) < customers:
        problems.append(f"only {len(seen)} of {customers} customers seen")
    flipped = sorted(c for c, v in seen.items() if {"on", "off"} <= v)
    if flipped:
        problems.append(f"customers seen both on and off: {', '.join(flipped)}")
    headless = sorted(c for c, v in seen.items() if "none" in v)
    if headless:
        problems.append(f"answers without X-Stock-Precheck for: {', '.join(headless[:10])}")
    share = 100 * sum(1 for v in seen.values() if "on" in v) / max(len(seen), 1)
    if abs(share - percent) > 5:
        problems.append(f"share {share:.0f} % is not within 5 p.p. of {percent} %")
    return share, problems


def main(argv):
    percent = int(argv[1])
    text = open(argv[2], encoding="utf-8").read()
    line = next((l for l in text.splitlines() if l.startswith("SUMMARY ")), None)
    if line is None:
        print("no k6 summary in " + argv[2])
        return 1
    share, problems = check(percent, json.loads(line[len("SUMMARY "):]))
    print(f"{share:.0f}")
    for p in problems:
        print(p, file=sys.stderr)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
