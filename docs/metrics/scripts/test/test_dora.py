#!/usr/bin/env python3
"""Tests of dora.py: a small Git repository built here and a local server with synthetic GitHub answers.

    python3 docs/metrics/scripts/test/test_dora.py        (standard library and git, no network)
"""
import contextlib
import csv
import http.server
import io
import os
import re
import subprocess
import sys
import tempfile
import threading
import time
import unittest
from datetime import datetime, timezone
from pathlib import Path
from unittest import mock
from urllib.parse import parse_qs, urlsplit

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
import dora  # noqa: E402

REPO = "example-org/synthetic-repo"


def utc(text):
    return datetime.fromisoformat(text).replace(tzinfo=timezone.utc)


class Repo:
    """main of the synthetic repository: pull requests 101-106 with fixed dates, so the commits are always the same."""

    def __init__(self, root):
        self.root = Path(root)
        self.sha = {}
        self.git("init", "-q", "-b", "main")
        self.commit("chore: start", "2026-11-02T09:00:00Z", {"README.md": "x"}, committer="Dev")
        self.git("checkout", "-q", "-b", "feat/a")
        self.commit("feat: a1", "2026-11-02T12:00:00Z", {"svc/App.java": "a1"}, committer="Dev")
        self.commit("feat: a2", "2026-11-03T08:00:00Z",
                    {"svc/App.java": "a2", "impacts/impact_2026_11_03_09.00.00.md": "x"}, committer="Dev")
        self.git("checkout", "-q", "main")
        self.git("merge", "-q", "--no-ff", "feat/a", "-m",
                 "Merge pull request #101 from example-org/feat/a\n\nfeat: a", when="2026-11-03T12:00:00Z")
        self.sha[101] = self.head()
        self.squash(102, "feat: b (#102)", "2026-11-04T10:00:00Z",
                    {"svc/App.java": "b", "impacts/impact_2026_11_04_09.00.00.md": "x"})
        self.squash(103, "fix(svc): repair b (#103)", "2026-11-05T10:00:00Z", {"svc/App.java": "b2"})
        self.squash(104, "docs: c (#104)", "2026-11-11T10:00:00Z", {"docs/c.md": "c", "svc/README.md": "c"})
        self.squash(105, "fix: late (#105)", "2026-11-25T10:00:00Z", {"svc/App.java": "late"})
        self.squash(106, "ci: d", "2026-11-26T10:00:00Z", {".github/workflows/ci.yml": "d"})

    def git(self, *args, when="2026-11-02T00:00:00Z", committer="GitHub"):
        env = dict(os.environ, GIT_AUTHOR_NAME="Synthetic", GIT_AUTHOR_EMAIL="s@example.org", GIT_AUTHOR_DATE=when,
                   GIT_COMMITTER_NAME=committer, GIT_COMMITTER_EMAIL="c@example.org", GIT_COMMITTER_DATE=when,
                   GIT_CONFIG_GLOBAL=os.devnull, GIT_CONFIG_SYSTEM=os.devnull)
        return subprocess.run(["git", "-C", str(self.root), *args], check=True, env=env, encoding="utf-8",
                              capture_output=True).stdout

    def commit(self, message, when, files, committer="GitHub"):
        for name, text in files.items():
            (self.root / name).parent.mkdir(parents=True, exist_ok=True)
            (self.root / name).write_text(text, encoding="utf-8")
        self.git("add", ".")
        self.git("commit", "-q", "-m", message, when=when, committer=committer)

    def squash(self, number, message, when, files):
        self.commit(message, when, files)
        self.sha[number] = self.head()

    def head(self):
        return self.git("rev-parse", "HEAD").strip()


class FakeGitHub(http.server.BaseHTTPRequestHandler):
    """Answers from fixtures/, with pages, one primary and one secondary rate limit and the limit of 1000 results."""

    def do_GET(self):
        server, url = self.server, urlsplit(self.path)
        path, query = url.path.removeprefix(f"/repos/{REPO}"), parse_qs(url.query)
        server.seen.append((path, query, self.headers.get("Authorization")))
        if path in server.once:
            status, headers = server.once.pop(path)
            return self.answer(status, '{"message": "API rate limit exceeded"}', headers)
        page = query.get("page", ["1"])[0]
        link = {}
        if path == "/pulls":
            name = f"pulls-page{page}"
            if page == "1":
                link = {"Link": f'<{server.next_base}/repos/{REPO}/pulls?state=closed&page=2>; rel="next", '
                                f'<{server.next_base}/repos/{REPO}/pulls?state=closed&page=2>; rel="last"'}
        elif path == "/actions/runs":
            start, end = (utc(t.rstrip("Z")) for t in query["created"][0].split(".."))
            if (end - start).days > 20:
                name = "runs-too-many"
            elif start <= utc("2026-11-03T12:00:10") <= end:
                name = f"runs-page{page}"      # the server's search is coarse: every run comes with this window
                if page == "1":
                    link = {"Link": f'<{server.base}{self.path}&page=2>; rel="next"'}
            else:
                name = "runs-empty"
        elif found := re.fullmatch(r"/pulls/(\d+)/commits", path):
            name = f"commits-{found[1]}"
        elif found := re.fullmatch(r"/actions/runs/(\d+)/attempts/(\d+)", path):
            name = f"attempt-{found[1]}-{found[2]}"
        else:
            return self.answer(404, "{}", {})
        body = (HERE / "fixtures" / f"{name}.json").read_text(encoding="utf-8").replace("{{api}}", server.base)
        body = re.sub(r"\{\{sha:(\d+)\}\}", lambda m: server.shas[int(m[1])], body)
        self.answer(200, body, link)

    def answer(self, status, body, headers):
        data = body.encode()
        self.send_response(status)
        for key, value in headers.items():
            self.send_header(key, value)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def log_message(self, *args):
        pass


class DoraTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.temp = tempfile.TemporaryDirectory(ignore_cleanup_errors=True)
        cls.repo = Repo(cls.temp.name)

    @classmethod
    def tearDownClass(cls):
        cls.temp.cleanup()

    def setUp(self):
        self.server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), FakeGitHub)
        self.server.base = self.server.next_base = f"http://127.0.0.1:{self.server.server_port}"
        self.server.shas, self.server.seen, self.server.once = self.repo.sha, [], {}
        threading.Thread(target=self.server.serve_forever, daemon=True).start()
        self.addCleanup(self.server.server_close)
        self.addCleanup(self.server.shutdown)

    def run_dora(self, *args, token="synthetic-token", api=False):
        """The rows of the CSV by week, with everything the script printed."""
        command = ["--repo-dir", str(self.repo.root), "--ref", "main", "--until", "2026-11-29T12:00:00+00:00", *args]
        if api:
            command += ["--api", REPO, "--api-url", self.server.base]
        out, err = io.StringIO(), io.StringIO()
        with tempfile.TemporaryDirectory() as target, mock.patch.dict(os.environ, {"GITHUB_TOKEN": token}), \
                contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
            self.code = dora.main([*command, "--csv", f"{target}/dora.csv"])
            path = Path(target, "dora.csv")
            rows = list(csv.DictReader(path.open(encoding="utf-8", newline=""))) if path.exists() else []
        self.out, self.err = out.getvalue(), err.getvalue()
        return {row["week"]: row for row in rows}

    # ---- Git alone

    def test_weeks_count_merges_and_keep_the_empty_ones(self):
        rows = self.run_dora()
        self.assertEqual(["2026-W45", "2026-W46", "2026-W47", "2026-W48"], list(rows))
        self.assertEqual(["3", "1", "0", "2"], [r["merges"] for r in rows.values()])
        self.assertEqual(["3", "0", "0", "2"], [r["code_merges"] for r in rows.values()])

    def test_direct_commit_is_no_merge(self):
        self.assertNotIn("chore: start", [c.title for c in dora.read_git(self.repo.root, "main")])

    def test_first_commit_from_a_merge_commit_or_from_the_impact_file(self):
        changes = {c.number: c for c in dora.read_git(self.repo.root, "main")}
        self.assertEqual((utc("2026-11-02T12:00:00"), "commits"), (changes[101].first, changes[101].first_from))
        self.assertEqual(utc("2026-11-03T08:00:00"), changes[101].impact)
        self.assertEqual((utc("2026-11-04T08:00:00"), "impact"), (changes[102].first, changes[102].first_from))
        self.assertIsNone(changes[103].first)

    def test_fix_is_charged_to_the_last_merge_of_the_same_files_within_the_window(self):
        rows = self.run_dora()
        self.assertEqual(("1", "33.3", "24.0"), tuple(rows["2026-W45"][k] for k in
                                                      ("followed_by_fix", "followed_by_fix_pct", "to_fix_median_h")))
        self.assertEqual("0", rows["2026-W48"]["followed_by_fix"])
        self.assertEqual("1", self.run_dora("--window-days", "30")["2026-W48"]["fix_merges"])
        changes = dora.read_git(self.repo.root, "main")
        dora.charge_fixes(changes, 30)
        self.assertEqual([102, 103], [c.number for c in changes if c.fixed_by])

    def test_git_alone_leaves_the_api_columns_empty(self):
        rows = self.run_dora()
        self.assertEqual({""}, {rows["2026-W45"][k] for k in ("red_pct", "restore_median_h", "lead_green_median_h")})
        self.assertEqual([], self.server.seen)

    def test_since_cuts_the_table_but_not_the_history(self):
        rows = self.run_dora("--since", "2026-11-05")
        self.assertEqual("1", rows["2026-W45"]["merges"])

    def test_berlin_time(self):
        self.assertEqual(utc("2026-10-25T00:30:00"), dora.from_berlin(datetime(2026, 10, 25, 2, 30)))
        self.assertEqual(utc("2026-10-25T02:30:00"), dora.from_berlin(datetime(2026, 10, 25, 3, 30)))
        self.assertEqual(utc("2026-07-01T10:00:00"), dora.from_berlin(datetime(2026, 7, 1, 12, 0)))
        # Sunday 23:30 UTC is already Monday, the next ISO week, in Berlin
        self.assertEqual("2026-W48", dora.week(utc("2026-11-22T23:30:00")))

    def test_no_week_twice_when_the_clocks_change(self):
        rows = dora.table([], None, dora.parse_since("2026-10-19"), utc("2026-11-04T10:00:00"))
        self.assertEqual(["2026-W43", "2026-W44", "2026-W45"], [r["week"] for r in rows])

    # ---- with the API

    def test_lead_time_from_the_pull_request(self):
        week45 = self.run_dora(api=True)["2026-W45"]
        # 24 h, 24 h, 1 h to the merge; 24.5 h, 48.3 h (green only with the next merge), 1.3 h to the green run
        self.assertEqual(("3", "24.0", "24.5"), (week45["lead_n"], week45["lead_merge_median_h"],
                                                 week45["lead_green_median_h"]))
        changes = dora.read_git(self.repo.root, "main")
        dora.read_api(dora.GitHub(self.server.base, REPO, ""), changes, changes[0].merged, utc("2026-11-30T00:00:00"))
        second = next(c for c in changes if c.number == 102)
        self.assertEqual(utc("2026-11-03T10:00:00"), second.first)           # author date, not the rebase
        self.assertEqual(utc("2026-11-05T10:20:00"), second.green)
        # without a number in its message, found by its commit
        self.assertEqual(utc("2026-11-26T09:00:00"), changes[-1].first)

    def test_red_share_and_reruns(self):
        rows = self.run_dora(api=True)
        self.assertEqual(("3", "1", "33.3"), tuple(rows["2026-W45"][k] for k in ("judged", "red", "red_pct")))
        # 105 went green on a re-run: no failed change, but counted; 106 has one cancelled run and one red
        self.assertEqual(("2", "1", "1"), tuple(rows["2026-W48"][k] for k in ("judged", "red", "rerun_green")))
        self.assertEqual(("0", ""), tuple(rows["2026-W46"][k] for k in ("judged", "red_pct")))

    def test_time_to_restore(self):
        rows = self.run_dora(api=True)
        self.assertEqual(("1", "24.2", "0"), tuple(rows["2026-W45"][k] for k in
                                                   ("restored", "restore_median_h", "still_red")))
        self.assertEqual(("1", "1.0", "1"), tuple(rows["2026-W48"][k] for k in
                                                  ("restored", "restore_median_h", "still_red")))

    def test_red_twice_is_one_red_time(self):
        def result(hour, conclusion, workflow=1):
            when = utc(f"2026-11-04T{hour:02d}:00:00")
            return dora.Result(workflow, hour, "", "push", when, when, conclusion, True)
        times = dora.red_times([result(8, "failure"), result(9, "success", workflow=2), result(10, "cancelled"),
                                result(11, "timed_out"), result(12, "success"), result(13, "success")])
        self.assertEqual([(utc("2026-11-04T08:00:00"), utc("2026-11-04T12:00:00"))], times)

    def test_more_than_1000_results_are_asked_in_smaller_windows(self):
        self.run_dora(api=True)
        windows = [q["created"][0] for p, q, _ in self.server.seen if p == "/actions/runs" and "page" not in q]
        self.assertEqual(3, len(windows))

    def test_rate_limits_are_waited_for(self):
        self.server.once = {
            "/pulls/102/commits": (403, {"x-ratelimit-remaining": "0", "x-ratelimit-reset": str(int(time.time()) + 40)}),
            "/pulls/103/commits": (429, {"retry-after": "7"}),
            "/pulls/104/commits": (502, {})}
        with mock.patch.object(dora.time, "sleep") as sleep:
            rows = self.run_dora(api=True)
        self.assertEqual("3", rows["2026-W45"]["lead_n"])
        waits = sorted(c.args[0] for c in sleep.call_args_list)
        self.assertEqual(3, len(waits))
        self.assertEqual(7, waits[1])
        self.assertTrue(38 <= waits[2] <= 42, waits)

    def test_a_long_rate_limit_and_a_refusal_end_the_run(self):
        self.server.once = {"/pulls": (403, {"x-ratelimit-remaining": "0", "x-ratelimit-reset": "99999999999"})}
        self.assertEqual({}, self.run_dora(api=True))
        self.assertEqual(1, self.code)
        self.assertIn("rate limit", self.err)
        self.server.once = {"/pulls": (403, {"x-ratelimit-remaining": "55"})}
        with mock.patch.object(dora.time, "sleep") as sleep:
            self.run_dora(api=True)
        self.assertEqual(1, self.code)
        self.assertIn("403", self.err)
        sleep.assert_not_called()

    def test_the_token_goes_to_the_api_only(self):
        self.run_dora(api=True)
        self.assertEqual({"Bearer synthetic-token"}, {token for _, _, token in self.server.seen})
        self.assertNotIn("synthetic-token", self.out + self.err)
        self.server.next_base = "http://localhost:1"
        self.assertEqual({}, self.run_dora(api=True))
        self.assertIn("next page on another host", self.err)
        self.assertEqual(1, self.code)
        self.server.once = {"/pulls": (302, {"Location": f"http://localhost:{self.server.server_port}/elsewhere"})}
        self.assertEqual({}, self.run_dora(api=True))
        self.assertIn("redirects to another host", self.err)

    def test_a_shallow_clone_is_refused(self):
        with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as target:
            subprocess.run(["git", "clone", "-q", "--depth", "1", self.repo.root.as_uri(), target], check=True)
            self.assertEqual({}, self.run_dora("--repo-dir", target))
        self.assertIn("shallow clone", self.err)

    def test_markdown_names_the_source(self):
        self.run_dora()
        self.assertIn("| 2026-W45 | 3 | 3 |", self.out)
        self.run_dora(api=True)
        self.assertIn("GitHub", self.out)


if __name__ == "__main__":
    unittest.main()
