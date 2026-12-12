#!/usr/bin/env python3
"""Checks that a Chaos Mesh experiment of 24 cannot reach beyond its blast radius.

    check-experiments.py FILE

Rules: a known kind; every selector names exactly the namespace hephaestus-24 and has labelSelectors; any
namespaces line anywhere is [hephaestus-24]; a chaos (not a Workflow) has a duration; every Workflow template has a
deadline. Line-based on purpose (no YAML library needed): it reads the files in the style they are written here.
Prints "OK <file>" or one line per problem and exits 1.
"""
import re
import sys

KINDS = {"NetworkChaos", "PodChaos", "HTTPChaos", "StressChaos", "DNSChaos", "TimeChaos", "Workflow"}
NAMESPACES_OK = "namespaces: [hephaestus-24]"


def indent(line):
    return len(line) - len(line.lstrip(" "))


def check(text):
    lines = text.splitlines()
    problems = []
    kind = next((l.split(":", 1)[1].strip() for l in lines if l.startswith("kind:")), None)
    if kind not in KINDS:
        problems.append(f"unknown kind {kind}")
    for n, line in enumerate(lines, 1):
        if line.strip().startswith("namespaces:") and line.strip() != NAMESPACES_OK:
            problems.append(f"line {n}: {line.strip()} (only [hephaestus-24])")
        if re.match(r"^\s*selector:\s*$", line):
            depth = indent(line)
            block = []
            for follow in lines[n:]:
                if follow.strip() and indent(follow) <= depth:
                    break
                block.append(follow.strip())
            if NAMESPACES_OK not in block:
                problems.append(f"line {n}: selector without {NAMESPACES_OK}")
            if "labelSelectors:" not in block:
                problems.append(f"line {n}: selector without labelSelectors (the whole namespace would be hit)")
    if kind == "Workflow":
        templates = sum(1 for l in lines if re.match(r"^\s*- name:", l))
        deadlines = sum(1 for l in lines if re.match(r"^\s*deadline:", l))
        if deadlines < templates:
            problems.append(f"{templates} templates but {deadlines} deadlines")
    elif kind in KINDS and not any(re.match(r"^  duration:", l) for l in lines):
        problems.append("no duration (the fault would stay until deleted)")
    return problems


def main(argv):
    with open(argv[1], encoding="utf-8") as f:
        problems = check(f.read())
    for p in problems:
        print(f"{argv[1]}: {p}")
    if not problems:
        print(f"OK {argv[1]}")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
