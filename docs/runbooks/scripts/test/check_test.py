#!/usr/bin/env python3
"""Tests of check.py on small made-up repositories. Run: python3 docs/runbooks/scripts/test/check_test.py"""
import pathlib
import sys
import tempfile
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))
import check  # noqa: E402

RULE = """kind: PrometheusRule
spec:
  groups:
    - name: a
      rules:
        - record: some:ratio
          expr: 1
        - alert: Burning
          expr: 1
          annotations: {%s}
"""
ROW = "| `Burning` | `page` | [burning.md](burning.md) |\n"
URL = f"runbook_url: {check.BASE}docs/runbooks/burning.md"


class CheckTest(unittest.TestCase):
    def problems(self, annotation=URL, registry=ROW, runbooks=("burning.md",), rule=RULE):
        with tempfile.TemporaryDirectory() as folder:
            root = pathlib.Path(folder)
            (root / "20-x/k8s").mkdir(parents=True)
            (root / "docs/runbooks").mkdir(parents=True)
            (root / "20-x/k8s/rule.yaml").write_text(rule % annotation if "%s" in rule else rule, encoding="utf-8")
            (root / "docs/runbooks/README.md").write_text(registry, encoding="utf-8")
            for name in runbooks:
                (root / "docs/runbooks" / name).write_text("text", encoding="utf-8")
            return "\n".join(check.problems(root)[1])

    def test_an_alert_with_its_runbook(self):
        self.assertEqual(self.problems(), "")

    def test_an_alert_without_a_runbook(self):
        self.assertIn("has no runbook_url", self.problems(annotation="summary: x"))

    def test_a_link_to_nowhere(self):
        self.assertIn("does not exist", self.problems(runbooks=()))

    def test_a_runbook_missing_in_the_registry(self):
        self.assertIn("no row", self.problems(registry="nothing"))

    def test_a_runbook_nobody_uses(self):
        self.assertIn("no alert points", self.problems(runbooks=("burning.md", "old.md")))

    def test_finding_nothing_is_a_failure(self):
        self.assertIn("wrong place", self.problems(rule="kind: Service\n"))


if __name__ == "__main__":
    unittest.main()
