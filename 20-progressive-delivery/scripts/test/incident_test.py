#!/usr/bin/env python3
"""Tests of triage.py and incident_report.py. Run: python3 20-progressive-delivery/scripts/test/incident_test.py"""
import contextlib
import io
import pathlib
import sys
import tempfile
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))
import incident_report  # noqa: E402
import triage  # noqa: E402

COUNT = 'http_server_requests_seconds_count{error="none",method="GET",outcome="X",status="%s",uri="%s"} %s\n'


def pod(name, good, bad, ready=True):
    """A pod which gave `good` 200 answers and `bad` 503 answers between the two samples, and had failed before."""
    before = COUNT % (200, "/api/stock/{sku}", "1.0E3") + COUNT % (503, "UNKNOWN", "50.0")
    after = COUNT % (200, "/api/stock/{sku}", 1000 + good) + COUNT % (503, "UNKNOWN", 50 + bad)
    after += COUNT % (503, "/actuator/health/{*path}", 900)
    return {"name": name, "ready": ready, "before": before, "after": after}


def found(pods, ready=1, age=7200):
    return triage.verdict({"database": {"ready": ready, "wanted": 1}, "release_age_s": age, "pods": pods})[-1]


class TriageTest(unittest.TestCase):
    def test_a_database_which_is_down_comes_first(self):
        self.assertEqual(found([pod("a", 0, 0, False), pod("b", 0, 9, False)], ready=0, age=60), "verdict: database")

    def test_one_sick_pod_among_healthy_ones(self):
        self.assertEqual(found([pod("a", 40, 0), pod("b", 0, 40), pod("c", 40, 0)], age=60), "verdict: pod b")

    def test_every_pod_sick_after_a_fresh_release(self):
        self.assertEqual(found([pod("a", 24, 16), pod("b", 20, 12)], age=600), "verdict: release")

    def test_every_pod_sick_without_a_release_is_not_blamed_on_one(self):
        self.assertEqual(found([pod("a", 24, 16), pod("b", 20, 12)], age=86400), "verdict: unknown")

    def test_errors_of_the_past_and_of_the_actuator_do_not_count(self):
        self.assertEqual(found([pod("a", 40, 0), pod("b", 40, 0)]), "verdict: healthy")

    def test_four_percent_everywhere_is_a_bad_release_and_not_health(self):
        self.assertEqual(found([pod("a", 96, 4), pod("b", 96, 4)], age=600), "verdict: release")

    def test_one_error_is_told_and_blames_nobody(self):
        self.assertEqual(found([pod("a", 100, 0), pod("b", 99, 1)]), "verdict: few")

    def test_a_lost_sample_does_not_blame_the_pod_for_its_whole_life(self):
        lost = pod("a", 40, 0) | {"before": ""}
        self.assertEqual(found([lost, pod("b", 40, 0)], age=60), "verdict: unknown")

    def test_a_pod_restarted_between_the_samples_has_no_data(self):
        restarted = pod("a", 40, 0) | {"after": COUNT % (200, "/api/stock/{sku}", 3)}
        self.assertEqual(found([restarted, pod("b", 40, 0)]), "verdict: unknown")

    def test_silence_is_not_health(self):
        self.assertEqual(found([pod("a", 1, 0)]), "verdict: unknown")
        self.assertEqual(found([]), "verdict: unknown")


class ReportTest(unittest.TestCase):
    def report(self, diagnosis, recovered="95"):
        rows = f"cause,event,seconds,note\npod,page,45,\npod,diagnosis,63,{diagnosis}\npod,mitigation,80,\n" \
               f"pod,recovered,{recovered},\npod,resolved,300,\n"
        with tempfile.TemporaryDirectory() as folder, contextlib.redirect_stdout(io.StringIO()) as out:
            path = pathlib.Path(folder) / "raw.csv"
            path.write_text(rows, encoding="utf-8")
            return incident_report.main(path), out.getvalue()

    def test_a_finished_incident(self):
        code, text = self.report("pod inventory-1")
        self.assertEqual(code, 0)
        self.assertIn("| pod | 45 s | 63 s | 80 s | 95 s | 300 s | pod inventory-1 |", text)

    def test_a_wrong_diagnosis_fails(self):
        self.assertEqual(self.report("release")[0], 1)

    def test_a_service_which_did_not_come_back_fails(self):
        self.assertEqual(self.report("pod inventory-1", "")[0], 1)


if __name__ == "__main__":
    unittest.main()
