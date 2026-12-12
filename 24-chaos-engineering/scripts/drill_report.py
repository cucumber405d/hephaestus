#!/usr/bin/env python3
"""Markdown table of the 24 drill from the raw.txt that drills.sh writes.

    drill_report.py <raw.txt>

raw.txt holds, per experiment, "<ID> OK|FAIL <reason>|UNSUPPORTED <reason>" and, when the run printed one,
"RESULT <ID> key=value ...". A number the run did not print is shown as a dash.
"""
import re
import sys

DASH = "—"
HEADER = """# 24 drill: Chaos Mesh against the 08 services

Each experiment starts on fresh Inventory and Supplier pods. "held": the hypothesis held; "finding": the experiment
checks a weakness or a limit it found; "FAILED" and "unsupported" say why there are no numbers.

| Experiment | Fault | Outcome | Numbers |
|---|---|---|---|"""

# id: (fault, outcome when OK, numbers template)
EXPERIMENTS = {
    "E1": ("Supplier packets delayed 1.5 s (NetworkChaos)", "held",
           "spring median {spring_median_ms} ms (fastest {spring_fastest_ms} ms); breakers answer at once from request "
           "r4j {r4j_fast_from}, sccb {sccb_fast_from}"),
    "E2": ("Supplier down (PodChaos pod-failure)", "held",
           "spring median {spring_median_ms} ms (fastest {spring_fastest_ms} ms); breakers answer at once from request "
           "r4j {r4j_fast_from}, sccb {sccb_fast_from}"),
    "E3": ("Supplier answers 503 (HTTPChaos)", "held",
           "Supplier calls for 12 requests: spring {spring_calls}, r4j {r4j_calls}, sccb {sccb_calls}"),
    "E4": ("Redis killed (PodChaos pod-kill)", "held",
           "live while killed {live_answers_while_killed}; cache writes lost {lost_cache_writes}, cache back after "
           "{cache_back_after_s} s"),
    "E5": ("Inventory CPU stress (StressChaos)", "held",
           "median/p99 ms without → with stress: r4j {r4j_base_ms} → {r4j_stress_ms}, sccb {sccb_base_ms} → "
           "{sccb_stress_ms}, spring {spring_base_ms} → {spring_stress_ms}"),
    "E6": ("Supplier name not resolved (DNSChaos)", "finding", "not injected: {reason}"),
    "E7": ("Inventory clock 1 h behind (TimeChaos)", "held",
           "fetchedAt {fetched_behind_s} s behind; r4j breaker at once from request {r4j_fast_from}"),
    "W": ("Slow Supplier → Redis killed → Supplier down (Workflow + StatusCheck)", "finding",
          "aborted by the status check after {scenario_aborted_after_s} s ({cause}); failing check aborts after "
          "{abort_check_after_s} s"),
}


class Missing(dict):
    def __missing__(self, key):
        return DASH


def parse(lines):
    status, results = {}, {}
    for line in lines:
        line = line.strip()
        if line.startswith("RESULT "):
            parts = line.split()
            results[parts[1]] = Missing(p.split("=", 1) for p in parts[2:] if "=" in p)
        elif line:
            m = re.match(r"^(\S+) (OK|FAIL|UNSUPPORTED)\b ?(.*)$", line)
            if m:
                status[m.group(1)] = (m.group(2), m.group(3))
    return status, results


def row(eid, status, results):
    fault, held, template = EXPERIMENTS[eid]
    state, reason = status.get(eid, ("MISSING", ""))
    if state == "OK":
        return f"| {eid} | {fault} | {held} | {template.format_map(results.get(eid, Missing()))} |"
    if state == "FAIL":
        return f"| {eid} | {fault} | FAILED: {reason} | {DASH} |"
    if state == "UNSUPPORTED":
        return f"| {eid} | {fault} | unsupported | {DASH} |"
    return f"| {eid} | {fault} | not run | {DASH} |"


def main(argv):
    # The table has arrows and dashes; a Windows console defaults to cp1252
    sys.stdout.reconfigure(encoding="utf-8")
    with open(argv[1], encoding="utf-8") as f:
        status, results = parse(f)
    print(HEADER)
    for eid in EXPERIMENTS:
        print(row(eid, status, results))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
