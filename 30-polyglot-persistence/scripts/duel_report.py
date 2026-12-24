#!/usr/bin/env python3
"""Reports of the duels.
    duel_report.py quality <side> <search url> <queries.json> <items.ndjson>
        asks the labelled queries; one line {"side","ability","ok"} per query on stdout
    duel_report.py report <directory>
        the tables and the verdict from abilities.ndjson, runs.ndjson and sizes.ndjson in the directory
The rule was written before the first measurement: the separate store wins if it can do something our queries need and
PostgreSQL cannot without third-party extensions, or if its p95 is at least three times better. Otherwise PostgreSQL is
enough. The p95 is the one over all requests of a run; of the three runs the median counts. Exit 0 whoever wins, 1 when
the measurement itself is no good (failed requests, a missing side).
"""
import json
import re
import statistics
import sys
import urllib.parse
import urllib.request

POSTGRES = "PostgreSQL"
FACTOR = 3


def lines(path):
    with open(path, encoding="utf-8") as f:
        return [json.loads(line) for line in f if line.strip()]


def matches(query, item):
    return (re.search(query["name"], item["name"]) if "name" in query else True) \
        and (re.search(query["description"], item["description"]) if "description" in query else True) \
        and item["category"] == query.get("category", item["category"])


def quality(side, url, queries, items):
    known = {i["id"]: i for i in lines(items)}
    with open(queries, encoding="utf-8") as f:
        labelled = json.load(f)["queries"]
    for query in labelled:
        parameters = {k: query[k] for k in ("q", "category") if k in query}
        with urllib.request.urlopen(f"{url}?{urllib.parse.urlencode(parameters)}") as answer:
            hits = json.load(answer)["items"][:5]
        wanted = min(5, sum(1 for i in known.values() if matches(query, i)))
        right = sum(1 for h in hits if matches(query, known[h["id"]]))
        ability = f'{query["kind"]}: {query["q"]}' + (f' in {query["category"]}' if "category" in query else "")
        print(json.dumps({"side": side, "ability": ability, "ok": right >= wanted == len(hits[:wanted])},
                         ensure_ascii=False))


def ms(micros):
    return f"{micros / 1000:.2f}"


def report(directory):
    runs = lines(f"{directory}/runs.ndjson")
    abilities = lines(f"{directory}/abilities.ndjson")
    sizes = lines(f"{directory}/sizes.ndjson")
    sides = list(dict.fromkeys(r["side"] for r in runs))
    if len(sides) != 2 or POSTGRES not in sides:
        sys.exit(f"FAIL  two sides are needed, one of them {POSTGRES}: {sides}")
    other = next(s for s in sides if s != POSTGRES)
    lost = sum(r["failed"] for r in runs)
    if lost:
        sys.exit(f"FAIL  {lost} requests failed: these times say nothing")
    if len({sum(1 for r in runs if r["side"] == s) for s in sides}) != 1:
        sys.exit("FAIL  the sides have a different number of runs")

    can = {s: {a["ability"]: a["ok"] for a in abilities if a["side"] == s} for s in sides}
    if not can[POSTGRES] or can[POSTGRES].keys() != can[other].keys():
        sys.exit("FAIL  the two sides were not asked the same")
    print(f"| What our queries need | {POSTGRES} | {other} |\n|---|---|---|")
    for ability in can[POSTGRES]:
        print(f"| {ability} | {' | '.join('yes' if can[s][ability] else 'NO' for s in (POSTGRES, other))} |")
    print(f"| together | {' | '.join(f'{sum(can[s].values())} of {len(can[s])}' for s in (POSTGRES, other))} |")

    def median(side, op, value):
        return statistics.median(r["ops"][op][value] for r in runs if r["side"] == side)

    count = len(runs) // 2
    print(f"\n| Time in the store, ms (median of {count} runs) | {POSTGRES} p50 | {POSTGRES} p95 | {other} p50 "
          f"| {other} p95 | p95 ratio |\n|---|---:|---:|---:|---:|---:|")
    for op in [o for o in runs[0]["ops"] if o != "all"] + ["all"]:
        p, o = median(POSTGRES, op, "p95"), median(other, op, "p95")
        print(f"| {op.replace('_', ' ')} | {ms(median(POSTGRES, op, 'p50'))} | {ms(p)} "
              f"| {ms(median(other, op, 'p50'))} | {ms(o)} | {p / o:.2f} |")
    for side in (POSTGRES, other):
        each = ", ".join(ms(r["ops"]["all"]["p95"]) for r in runs if r["side"] == side)
        print(f"\n{side}: p95 of the runs {each} ms")

    print(f"\n| Space, MB | {POSTGRES} | {other} |\n|---|---:|---:|")
    space = {s: {z["what"]: z["bytes"] for z in sizes if z["side"] == s} for s in sides}
    for what in dict.fromkeys(z["what"] for z in sizes):
        print(f"| {what} | " + " | ".join(
            f"{space[s][what] / 1e6:.1f}" if what in space[s] else "-" for s in (POSTGRES, other)) + " |")

    only = [a for a in can[POSTGRES] if can[other][a] and not can[POSTGRES][a]]
    ratio = median(POSTGRES, "all", "p95") / median(other, "all", "p95")
    if only:
        verdict = f"{other} wins: only it can do {'; '.join(only)}"
    elif ratio >= FACTOR:
        verdict = f"{other} wins: its p95 is {ratio:.2f} times better"
    else:
        speed = f"the p95 of {other} is {ratio:.2f} times better" if ratio >= 1 \
            else f"the p95 of {other} is {1 / ratio:.2f} times worse"
        verdict = f"PostgreSQL is enough: {speed}, and {other} can do nothing that PostgreSQL cannot"
    print(f"\nVERDICT  {verdict}")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8", newline="\n")
    if len(sys.argv) == 6 and sys.argv[1] == "quality":
        quality(*sys.argv[2:])
    elif len(sys.argv) == 3 and sys.argv[1] == "report":
        report(sys.argv[2])
    else:
        sys.exit(__doc__)
