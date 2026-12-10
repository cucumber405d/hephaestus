#!/usr/bin/env python3
"""Checks a flagd flag file before it reaches flagd, which would otherwise log the error and keep the old set.

usage: check-flags.py <flags.json>    prints "flags OK" or one line per problem, exit 1 on any problem
Rules: every variant of a flag has the same JSON type; defaultVariant names a variant; variants named by targeting
("fractional" buckets, "if" results) exist; fractional weights add up to 100; metadata has owner, kind and review-by
(a date YYYY-MM-DD not in the past, or "permanent" for ops and permission flags) so release toggles get removed."""
import datetime
import json
import sys

KINDS = {"release", "ops", "permission", "experiment"}


def kind_of(value):
    if isinstance(value, bool):
        return "boolean"
    if isinstance(value, (int, float)):
        return "number"
    return type(value).__name__


def named_variants(node):
    """Variant names a targeting rule can return: fractional buckets and string results of "if"."""
    names = []
    if isinstance(node, dict):
        for op, args in node.items():
            if op == "fractional":
                names += [bucket[0] for bucket in args if isinstance(bucket, list) and bucket]
            elif op == "if":
                names += [a for i, a in enumerate(args) if isinstance(a, str) and (i % 2 == 1 or i == len(args) - 1)]
                for a in args:
                    names += named_variants(a)
            else:
                names += named_variants(args)
    elif isinstance(node, list):
        for item in node:
            names += named_variants(item)
    return names


def fractional_weights(node):
    found = []
    if isinstance(node, dict):
        for op, args in node.items():
            if op == "fractional":
                found.append(sum(b[1] for b in args if isinstance(b, list) and len(b) > 1))
            else:
                found += fractional_weights(args)
    elif isinstance(node, list):
        for item in node:
            found += fractional_weights(item)
    return found


def check(flags, today):
    problems = []
    for key, flag in flags.get("flags", {}).items():
        variants = flag.get("variants", {})
        if not variants:
            problems.append(f"{key}: no variants")
            continue
        if len({kind_of(v) for v in variants.values()}) > 1:
            problems.append(f"{key}: variants of mixed types {sorted({kind_of(v) for v in variants.values()})}")
        if flag.get("defaultVariant") not in variants:
            problems.append(f"{key}: defaultVariant {flag.get('defaultVariant')!r} is not a variant")
        for name in named_variants(flag.get("targeting", {})):
            if name not in variants:
                problems.append(f"{key}: targeting names unknown variant {name!r}")
        for total in fractional_weights(flag.get("targeting", {})):
            if total != 100:
                problems.append(f"{key}: fractional weights add up to {total}, not 100")
        meta = flag.get("metadata", {})
        for field in ("owner", "kind", "review-by"):
            if not meta.get(field):
                problems.append(f"{key}: metadata.{field} missing")
        if meta.get("kind") and meta["kind"] not in KINDS:
            problems.append(f"{key}: metadata.kind {meta['kind']!r} not one of {sorted(KINDS)}")
        review = meta.get("review-by")
        if review and review != "permanent":
            try:
                if datetime.date.fromisoformat(review) < today:
                    problems.append(f"{key}: review-by {review} is past: remove the flag or set a new date")
            except ValueError:
                problems.append(f"{key}: review-by {review!r} is neither YYYY-MM-DD nor permanent")
        elif review == "permanent" and meta.get("kind") in ("release", "experiment"):
            problems.append(f"{key}: a {meta['kind']} flag cannot be permanent")
    return problems


def main():
    with open(sys.argv[1], encoding="utf-8") as f:
        flags = json.load(f)
    problems = check(flags, datetime.date.today())
    for problem in problems:
        print(problem)
    if problems:
        sys.exit(1)
    print("flags OK")


if __name__ == "__main__":
    main()
