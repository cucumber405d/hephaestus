#!/usr/bin/env python3
"""Tests of effort.py. Run: python3 docs/product/scripts/test/effort_test.py"""
import pathlib
import sys
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))
import effort  # noqa: E402

TEAM = {"people": 2, "net_hours_per_day": 5, "waiting_factor": 1.5, "minimum_days": 3}


class EffortTest(unittest.TestCase):
    def test_a_copied_line_is_not_counted_again(self):
        self.assertEqual(effort.fresh_lines("int copied = 1;\nint added = 2;\n", {"int copied = 1;"}), 1)

    def test_blank_lines_brackets_and_imports_do_not_count(self):
        self.assertEqual(effort.fresh_lines("package a;\nimport b.C;\n\n}\nint x = 1;\n", set()), 1)

    def test_plans_and_the_wrapper_are_nobodys_code(self):
        self.assertIsNone(effort.kind("10-x/docs/superpowers/plans/a.md"))
        self.assertIsNone(effort.kind("10-x/mvnw"))
        self.assertEqual(effort.kind("10-x/a/src/test/java/A.java"), "test")

    def test_hours_are_the_topic_plus_the_lines(self):
        self.assertEqual(effort.net_hours({"java": 40}, 10, {"java": 20}), 12)

    def test_days_include_waiting_and_never_drop_below_the_minimum(self):
        self.assertEqual(effort.working_days(100, TEAM), 15)
        self.assertEqual(effort.working_days(1, TEAM), 3)


if __name__ == "__main__":
    unittest.main()
