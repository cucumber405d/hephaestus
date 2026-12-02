#!/usr/bin/env python3
"""Turns the raw bench data into results.md.

Usage: bench_report.py <run dir>   (reads raw.csv, warmup.csv, images.csv, build-times.csv if present)
raw.csv: variant,run,ready_ms,started_ms,rss_start_mib,rss_load_mib,rps,p99_ms,failed_pct,status (one row per cold
         start; the load columns only on the run that carried the load; status ok | oom | exit:<code> | timeout |
         load-failed — every start that did not end "ok" is shown in the ready column, none disappears)
warmup.csv: variant,second_bucket,rps   (requests per second in 5 s windows of the first minute under load)
"""
import csv
from collections import Counter
import statistics
import sys
from pathlib import Path


def rows(path):
    if not path.exists():
        return []
    with path.open(newline="") as f:
        return list(csv.DictReader(f))


def num(value):
    return float(value) if value not in (None, "") else None


def spread(values, digits=0):
    values = [v for v in values if v is not None]
    if not values:
        return "-"
    fmt = f"{{:.{digits}f}}"
    median = fmt.format(statistics.median(values))
    if len(values) == 1:
        return median
    return f"{median} ({fmt.format(min(values))}–{fmt.format(max(values))})"


def single(values, digits=0):
    values = [v for v in values if v is not None]
    return f"{{:.{digits}f}}".format(values[-1]) if values else "-"


def main(run_dir):
    run = Path(run_dir)
    raw = rows(run / "raw.csv")
    images = {r["variant"]: r["mib"] for r in rows(run / "images.csv")}
    builds = {r["variant"]: r["seconds"] for r in rows(run / "build-times.csv")}
    variants = list(dict.fromkeys(r["variant"] for r in raw))
    out = [
        "| variant | ready ms, median (min–max) | Started in ms | memory after start MiB | memory after load MiB "
        "| req/s | p99 ms | failed requests % | image MiB | build s |",
        "|---|---|---|---|---|---|---|---|---|---|",
    ]
    for variant in variants:
        mine = [r for r in raw if r["variant"] == variant]
        bad = Counter(r["status"] for r in mine if r["status"] not in ("ok", "load-failed"))
        alive = [r for r in mine if r["status"] in ("ok", "load-failed")]
        ready = spread([num(r["ready_ms"]) for r in alive])
        if bad:
            failures = ", ".join(f"{'OOM' if s == 'oom' else s} ({n}/{len(mine)})" for s, n in bad.items())
            ready = failures + ("" if not alive else f"; {ready}")
        failed = [num(r["failed_pct"]) for r in alive]
        failed_cell = single(failed, 2)
        if any(f for f in failed if f):
            failed_cell += " ⚠"
        if any(r["status"] == "load-failed" for r in mine):
            failed_cell = "load failed"
        out.append(
            "| {} | {} | {} | {} | {} | {} | {} | {} | {} | {} |".format(
                variant,
                ready,
                spread([num(r["started_ms"]) for r in alive]),
                spread([num(r["rss_start_mib"]) for r in alive]),
                single([num(r["rss_load_mib"]) for r in alive]),
                single([num(r["rps"]) for r in alive]),
                single([num(r["p99_ms"]) for r in alive], 1),
                failed_cell,
                images.get(variant, "-"),
                builds.get(variant.split("@")[0], "-"),
            )
        )
    out += [
        "",
        "Memory: container memory as docker stats reports it (cgroup usage without inactive page cache), swap off.",
    ]
    warm = rows(run / "warmup.csv")
    if warm:
        buckets = sorted({int(r["second_bucket"]) for r in warm})
        out += ["", "Warm-up: requests per second in 5 s windows of the first minute under load", ""]
        out.append("| variant | " + " | ".join(f"{b}–{b + 5}s" for b in buckets) + " |")
        out.append("|---|" + "---|" * len(buckets))
        for variant in dict.fromkeys(r["variant"] for r in warm):
            by = {int(r["second_bucket"]): r["rps"] for r in warm if r["variant"] == variant}
            out.append(f"| {variant} | " + " | ".join(by.get(b, "-") for b in buckets) + " |")
    (run / "results.md").write_text("\n".join(out) + "\n", encoding="utf-8")
    print("\n".join(out))


if __name__ == "__main__":
    # Windows consoles default to cp1252: the report has characters it lacks (⚠, –)
    sys.stdout.reconfigure(encoding="utf-8")
    main(sys.argv[1])
