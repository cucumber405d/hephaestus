#!/usr/bin/env python3
"""Verdict on a SonarQube quality gate: api/qualitygates/project_status JSON on stdin -> exit 0 (OK) or 1 (anything
else), naming every failed condition. A response without a status is a failure, never a pass.
    curl ... api/qualitygates/project_status?analysisId=... | python3 sonar_gate.py
"""
import json
import sys


def main() -> int:
    try:
        status = json.load(sys.stdin)["projectStatus"]
        verdict = status["status"]
    except (ValueError, KeyError, TypeError) as e:
        print(f"quality gate UNKNOWN: unreadable project_status ({e})", file=sys.stderr)
        return 2
    if verdict == "OK":
        print("quality gate OK")
        return 0
    print(f"quality gate {verdict}", file=sys.stderr)
    for c in status.get("conditions", []):
        if c.get("status") != "OK":
            print(f"  {c.get('metricKey')} = {c.get('actualValue')} (fails when {c.get('comparator')} "
                  f"{c.get('errorThreshold')})", file=sys.stderr)
    return 1


if __name__ == "__main__":
    sys.exit(main())
