#!/usr/bin/env python3
"""DORA metrics of this repository by ISO week, from its Git history and, if asked, from the GitHub REST API.

    python3 docs/metrics/scripts/dora.py                                   Git only, works offline
    python3 docs/metrics/scripts/dora.py --api cucumber405d/hephaestus     and the API (GITHUB_TOKEN, read only)
    ... --csv dora.csv --markdown dora.md --details                        files; every change and what was found

There is no production here: a deployment is a pull request merged to main. What each number means, and what it cannot
say, is in docs/metrics/dora.md. Standard library and git only.
"""
import argparse
import csv
import json
import os
import re
import statistics
import subprocess
import sys
import time
import urllib.error
import urllib.request
from collections import Counter, defaultdict
from dataclasses import dataclass, field
from datetime import date, datetime, timedelta, timezone
from pathlib import Path
from urllib.parse import urlencode, urlsplit

RED = {"failure", "timed_out", "startup_failure"}
GREEN = {"success"}     # cancelled and skipped runs say nothing about the code
TEXT = re.compile(r"^(docs|impacts)/|\.(md|adoc)$|^LICENSE$", re.IGNORECASE)
FIX = re.compile(r"^(fix(\([^)]*\))?!?:|revert\b)", re.IGNORECASE)
IMPACT = re.compile(r"^impacts/impact_(\d{4}_\d\d_\d\d_\d\d\.\d\d\.\d\d)\.md$")


class Failure(Exception):
    """Ends the run with a message: half of the data would look like good numbers."""


# ---- time: impact files and weeks are in Berlin time; Python on Windows has no time zone database

def _last_sunday(year, month):
    """01:00 UTC of the last Sunday: the moment the EU changes its clocks (March and October have 31 days)."""
    last = datetime(year, month, 31, 1, tzinfo=timezone.utc)
    return last - timedelta(days=(last.weekday() + 1) % 7)


def _offset(moment):
    summer = _last_sunday(moment.year, 3) <= moment < _last_sunday(moment.year, 10)
    return timedelta(hours=2 if summer else 1)


def to_berlin(moment):
    return moment.astimezone(timezone.utc) + _offset(moment)


def from_berlin(local):
    """A naive Berlin time in UTC; the repeated hour in October counts as summer time."""
    summer = local.replace(tzinfo=timezone.utc) - timedelta(hours=2)
    return summer if _offset(summer) == timedelta(hours=2) else summer + timedelta(hours=1)


def week(moment):
    year, number, _ = to_berlin(moment).isocalendar()
    return f"{year}-W{number:02d}"


def parse_time(text):
    return datetime.fromisoformat(text.replace("Z", "+00:00")).astimezone(timezone.utc)


def parse_since(text):
    return from_berlin(datetime.combine(date.fromisoformat(text), datetime.min.time()))


def hours(start, end):
    return (end - start).total_seconds() / 3600


# ---- Git

@dataclass
class Change:
    """One pull request merged to main."""
    sha: str
    number: int | None
    title: str
    merged: datetime
    files: list
    first: datetime | None = None       # start of the lead time and where it comes from: commits, impact, api
    first_from: str = ""
    impact: datetime | None = None      # the earliest impact file that the change adds
    fixed_by: list = field(default_factory=list)
    green: datetime | None = None       # every workflow that the merge started has been green on main since
    judged: bool = False
    red: bool = False
    rerun_green: bool = False

    @property
    def code(self):
        return any(not TEXT.search(f) for f in self.files)

    @property
    def fix(self):
        return bool(FIX.match(self.title))


def git(repo, *args):
    done = subprocess.run(["git", "-C", str(repo), "-c", "core.quotepath=off", *args], capture_output=True,
                          encoding="utf-8", check=False)
    if done.returncode:
        raise Failure(f"git {args[0]}: {done.stderr.strip()}")
    return done.stdout


def read_git(repo, ref):
    """The merged pull requests of ref, oldest first."""
    if git(repo, "rev-parse", "--is-shallow-repository").strip() == "true":
        raise Failure("shallow clone: the history is cut; fetch it all (actions/checkout: fetch-depth: 0)")
    log = git(repo, "log", "--first-parent", "--reverse", "--diff-merges=first-parent", "--no-renames", "--name-status",
              "--format=%x1e%H%x1f%P%x1f%cn%x1f%cI%x1f%B%x1f", ref, "--")
    changes = []
    for record in log.split("\x1e")[1:]:
        sha, parents, committer, when, message, names = record.split("\x1f")
        subject, _, body = message.strip().partition("\n")
        merge = re.match(r"Merge pull request #(\d+) ", subject)
        squash = re.search(r"\(#(\d+)\)$", subject)
        if not (merge or squash or committer == "GitHub"):
            continue                    # a commit pushed to main by hand
        number = int((merge or squash)[1]) if merge or squash else None
        title = body.strip().partition("\n")[0] if merge and body.strip() else subject
        status = [line.split("\t", 1) for line in names.splitlines() if "\t" in line]
        change = Change(sha, number, title, parse_time(when), [name for _, name in status])
        stamps = [m[1] for kind, name in status if kind == "A" and (m := IMPACT.match(name))]
        if stamps:
            change.impact = from_berlin(datetime.strptime(min(stamps), "%Y_%m_%d_%H.%M.%S"))
        parents = parents.split()
        if len(parents) > 1:
            dates = git(repo, "log", "--format=%aI", f"{parents[0]}..{parents[1]}").split()
            change.first, change.first_from = min(map(parse_time, dates)), "commits"
        elif change.impact and change.impact <= change.merged:
            change.first, change.first_from = change.impact, "impact"
        changes.append(change)
    return changes


def charge_fixes(changes, window_days):
    """Every fix is charged to one earlier merge: the one that last changed most of the files the fix changes."""
    last = {}
    for index, change in enumerate(changes):
        files = [f for f in change.files if not TEXT.search(f)]
        if change.fix:
            touched = Counter(last[f] for f in files if f in last
                              and change.merged - changes[last[f]].merged <= timedelta(days=window_days))
            if touched:
                changes[max(touched, key=lambda i: (touched[i], i))].fixed_by.append(change)
        last.update(dict.fromkeys(files, index))


# ---- GitHub REST API

class SameHost(urllib.request.HTTPRedirectHandler):
    """urllib sends the Authorization header along with a redirect, to any host."""

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        if urlsplit(newurl)[:2] != urlsplit(req.full_url)[:2]:
            raise Failure("the API redirects to another host")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


class GitHub:
    TRIES = 5
    LONGEST_WAIT = 900

    def __init__(self, url, repository, token):
        self.url = url.rstrip("/")
        self.base = f"{self.url}/repos/{repository}"
        self.headers = {"Accept": "application/vnd.github+json", "User-Agent": "dora.py"}
        if token:
            self.headers["Authorization"] = f"Bearer {token}"
        self.opener = urllib.request.build_opener(SameHost)

    def get(self, url):
        """The JSON answer and the address of the next page."""
        if urlsplit(url)[:2] != urlsplit(self.url)[:2]:
            raise Failure("the API names a next page on another host")
        for attempt in range(1, self.TRIES + 1):
            try:
                with self.opener.open(urllib.request.Request(url, headers=self.headers), timeout=30) as answer:
                    following = re.search(r'<([^>]+)>;\s*rel="next"', answer.headers.get("Link") or "")
                    return json.load(answer), following and following[1]
            except urllib.error.HTTPError as error:
                problem, wait = f"HTTP {error.code}", self._wait(error, attempt)
            except (urllib.error.URLError, TimeoutError, ConnectionError) as error:
                problem, wait = str(error), 2 ** attempt
            if wait is None or attempt == self.TRIES:
                raise Failure(f"{urlsplit(url).path}: {problem}")
            if wait > self.LONGEST_WAIT:
                raise Failure(f"rate limit: the API wants a pause of {wait:.0f} s; run again later")
            print(f"{problem}, waiting {wait:.0f} s", file=sys.stderr)
            time.sleep(wait)

    @staticmethod
    def _wait(error, attempt):
        """Seconds to wait as the documentation of the rate limits asks; None for an answer that will not change."""
        if error.code >= 500:
            return 2 ** attempt
        if error.code not in (403, 429):
            return None
        if (after := error.headers.get("retry-after", "")).isdigit():
            return int(after)
        if error.headers.get("x-ratelimit-remaining") == "0":
            return max(1, int(error.headers.get("x-ratelimit-reset", "0")) - time.time() + 1)
        if error.code == 429 or b"secondary rate limit" in error.read():
            return 60 * 2 ** (attempt - 1)
        return None

    def pages(self, path, **query):
        url = f"{self.base}{path}?{urlencode({'per_page': 100, **query})}"
        while url:
            page, url = self.get(url)
            yield page

    def runs(self, start, end):
        """Runs on main created in the window; a search returns at most 1000, so a full window is halved."""
        span = f"{start:%Y-%m-%dT%H:%M:%SZ}..{end:%Y-%m-%dT%H:%M:%SZ}"
        found = []
        for page in self.pages("/actions/runs", branch="main", created=span):
            if page["total_count"] >= 1000 and end - start > timedelta(minutes=1):
                middle = (start + (end - start) / 2).replace(microsecond=0)
                return {**self.runs(start, middle), **self.runs(middle, end)}
            found += page["workflow_runs"]
        return {run["id"]: run for run in found}


@dataclass
class Result:
    """One finished attempt of a workflow run on main."""
    workflow: int
    run: int
    sha: str
    event: str
    created: datetime
    finished: datetime
    conclusion: str
    last: bool


def read_results(github, start, end):
    results = []
    for run in github.runs(start, end).values():
        if run["event"] == "pull_request" or run["status"] != "completed":
            continue                    # a fork's branch can be called main too
        attempts = [run]
        for number in range(run["run_attempt"] - 1, 0, -1):     # the list shows the last attempt only
            attempts.append(github.get(f"{github.base}/actions/runs/{run['id']}/attempts/{number}")[0])
        for attempt in attempts:
            results.append(Result(run["workflow_id"], run["id"], run["head_sha"], run["event"],
                                  parse_time(run["created_at"]), parse_time(attempt["updated_at"]),
                                  attempt["conclusion"], attempt is run))
    return sorted(results, key=lambda r: r.finished)


def read_api(github, changes, since, until):
    """Adds the first commit and the state of main to the changes; returns the red times of main."""
    by_sha, known = {c.sha: c for c in changes}, {}
    for page in github.pages("/pulls", state="closed", base="main"):
        for pull in page:
            if pull["merged_at"] and pull["merge_commit_sha"] in by_sha:
                known[pull["merge_commit_sha"]] = pull["number"]
    for change in changes:
        if change.merged < since:
            continue
        number = known.get(change.sha)
        if number is None:
            print(f"{change.sha[:7]}: no pull request with this merge commit", file=sys.stderr)
            continue
        commits = [c for page in github.pages(f"/pulls/{number}/commits") for c in page]
        change.number, change.first_from = number, "api"
        change.first = min(parse_time(c["commit"]["author"]["date"]) for c in commits)

    results = read_results(github, since, until)
    greens, of_merge = defaultdict(list), defaultdict(lambda: defaultdict(list))
    for result in results:
        if result.conclusion in GREEN:
            greens[result.workflow].append(result)
        if result.event == "push":
            of_merge[result.sha][result.workflow].append(result)
    for change in changes:
        workflows = of_merge.get(change.sha, {})
        started = [next((g.finished for g in greens[w] if g.created >= min(r.created for r in own)), None)
                   for w, own in workflows.items()]
        change.green = max(started) if started and None not in started else None
        own = [r for rs in workflows.values() for r in rs]
        change.judged = any(r.last and r.conclusion in RED | GREEN for r in own)
        change.red = any(r.last and r.conclusion in RED for r in own)
        change.rerun_green = not change.red and any(r.conclusion in RED for r in own)
    return red_times(results)


def red_times(results):
    """(start, end) of every red time of a workflow on main: first red result to the next green one, None if open."""
    since, times = {}, []
    for result in results:
        if result.conclusion in RED:
            since.setdefault(result.workflow, result.finished)
        elif result.conclusion in GREEN and result.workflow in since:
            times.append((since.pop(result.workflow), result.finished))
    return times + [(start, None) for start in since.values()]


# ---- the table

COLUMNS = ["week", "source", "merges", "code_merges", "fix_merges", "lead_n", "lead_merge_median_h",
           "lead_green_median_h", "followed_by_fix", "followed_by_fix_pct", "to_fix_median_h",
           "judged", "red", "red_pct", "rerun_green", "restored", "restore_median_h", "still_red"]


def median(values):
    values = list(values)
    return f"{statistics.median(values):.1f}" if values else ""


def percent(part, whole):
    return f"{100 * part / whole:.1f}" if whole else ""


def table(changes, reds, first_day, last_day):
    """One row per ISO week, weeks without a merge included; reds is None without the API."""
    rows, end = [], to_berlin(last_day).date()
    day = to_berlin(first_day).date()
    day -= timedelta(days=day.weekday())
    names = [week(from_berlin(datetime.combine(day + timedelta(days=n), datetime.min.time())))
             for n in range(0, (end - day).days + 1, 7)]
    for name in names:
        merged = [c for c in changes if week(c.merged) == name]
        code = [c for c in merged if c.code]
        fixed = [c for c in code if c.fixed_by]
        row = dict.fromkeys(COLUMNS, "")
        row |= {"week": name, "source": "git" if reds is None else "git+api", "merges": len(merged),
                "code_merges": len(code), "fix_merges": sum(c.fix for c in merged),
                "lead_n": sum(c.first is not None for c in merged),
                "lead_merge_median_h": median(hours(c.first, c.merged) for c in merged if c.first),
                "followed_by_fix": len(fixed), "followed_by_fix_pct": percent(len(fixed), len(code)),
                "to_fix_median_h": median(hours(c.merged, c.fixed_by[0].merged) for c in fixed)}
        if reds is not None:
            judged, red = sum(c.judged for c in merged), sum(c.red for c in merged)
            here = [(start, end) for start, end in reds if week(start) == name]
            row |= {"lead_green_median_h": median(hours(c.first, c.green) for c in merged if c.first and c.green),
                    "judged": judged, "red": red, "red_pct": percent(red, judged),
                    "rerun_green": sum(c.rerun_green for c in merged), "restored": sum(end is not None for _, end in here),
                    "restore_median_h": median(hours(start, end) for start, end in here if end),
                    "still_red": sum(end is None for _, end in here)}
        rows.append(row)
    return rows


def markdown(rows, window_days, until):
    git_part = [("Неделя", "week"), ("Мержи", "merges"), ("из них с кодом", "code_merges"), ("типа `fix`", "fix_merges"),
                ("Начало известно", "lead_n"), ("До мержа, ч", "lead_merge_median_h")]
    fix_part = [(f"За ними `fix` за {window_days} дн.", "followed_by_fix"), ("%", "followed_by_fix_pct"),
                ("До `fix`, ч", "to_fix_median_h")]
    api_part = [("До зелёного `main`, ч", "lead_green_median_h"), ("С прогонами", "judged"), ("Красные", "red"),
                ("%", "red_pct"), ("Зелёные с повтора", "rerun_green"), ("Восстановлений", "restored"),
                ("Восстановление, ч", "restore_median_h"), ("Ещё красные", "still_red")]
    with_api = rows[0]["source"] != "git"
    columns = git_part + (api_part if with_api else []) + fix_part
    source = "история Git и GitHub REST API" if with_api else "только история Git"
    lines = [f"Источник: {source}; до {to_berlin(until):%Y-%m-%d %H:%M} (Берлин). Часы — медианы.", "",
             "| " + " | ".join(title for title, _ in columns) + " |", "|---|" + "---:|" * (len(columns) - 1)]
    for row in rows:
        lines.append("| " + " | ".join(str(row[key]).replace(".", ",") if row[key] != "" else "—"
                                       for _, key in columns) + " |")
    return "\n".join(lines) + "\n"


def details(changes):
    for c in changes:
        start = f"{hours(c.first, c.merged):.1f} h from {c.first_from}" if c.first else "start unknown"
        fixes = ", ".join(f"#{f.number} after {hours(c.merged, f.merged):.1f} h" for f in c.fixed_by) or "-"
        print(f"{to_berlin(c.merged):%Y-%m-%d %H:%M}  #{c.number}  {'code' if c.code else 'text'}  {start}  "
              f"fixed by: {fixes}  {c.title}")


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--repo-dir", default=".")
    parser.add_argument("--ref", default="origin/main")
    parser.add_argument("--api", metavar="OWNER/NAME", help="ask the GitHub REST API about this repository too")
    parser.add_argument("--api-url", default=os.environ.get("GITHUB_API_URL") or "https://api.github.com")
    parser.add_argument("--since", type=parse_since, metavar="YYYY-MM-DD", help="first day (Berlin); default: all")
    parser.add_argument("--until", type=parse_time, metavar="TIME", help="end of the last week shown; default: now")
    parser.add_argument("--window-days", type=int, default=7, help="a fix later than this is charged to nobody")
    parser.add_argument("--csv", type=Path)
    parser.add_argument("--markdown", type=Path)
    parser.add_argument("--details", action="store_true", help="print every change, to check the numbers by hand")
    options = parser.parse_args(argv)
    for stream in (sys.stdout, sys.stderr):
        if hasattr(stream, "reconfigure"):
            stream.reconfigure(encoding="utf-8")    # the console of Windows
    until = options.until or datetime.now(timezone.utc)
    try:
        changes = [c for c in read_git(options.repo_dir, options.ref) if c.merged <= until]
        charge_fixes(changes, options.window_days)
        since = options.since or (changes[0].merged if changes else until)
        shown = [c for c in changes if c.merged >= since]
        if not shown:
            raise Failure(f"no pull request merged to {options.ref} in this time")
        reds = None
        if options.api:
            github = GitHub(options.api_url, options.api, os.environ.get("GITHUB_TOKEN", ""))
            reds = read_api(github, changes, since, until)
        rows = table(shown, reds, since, until)
    except Failure as failure:
        print(f"dora.py: {failure}", file=sys.stderr)
        return 1
    text = markdown(rows, options.window_days, until)
    if options.details:
        details(shown)
    print(text, end="")
    if options.markdown:
        options.markdown.write_text(text, encoding="utf-8", newline="\n")
    if options.csv:
        with options.csv.open("w", encoding="utf-8", newline="") as file:
            writer = csv.DictWriter(file, COLUMNS)
            writer.writeheader()
            writer.writerows(rows)
    return 0


if __name__ == "__main__":
    sys.exit(main())
