#!/usr/bin/env python3
"""Tests of rollback.py. Run: python3 20-progressive-delivery/scripts/test/rollback_test.py"""
import pathlib
import sys
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))
import rollback  # noqa: E402


def replicaset(number, image="app:1", version="v1", left=False):
    notes = {rollback.REVISION: str(number)} | ({rollback.ROLLED_BACK: "true"} if left else {})
    name = f"{image}-{version}"
    return {"metadata": {"name": name, "annotations": notes, "labels": {rollback.HASH: name}},
            "spec": {"template": {"metadata": {"labels": {"app": "inventory", rollback.HASH: name}},
                                  "spec": {"containers": [{"image": image, "env": [{"name": "V", "value": version}]}]}}}}


def state(*replicasets, failed=()):
    newest = max(replicasets, key=rollback.revision)
    return {"replicasets": list(replicasets), "rollout": {"status": {"currentPodHash": rollback.pod_hash(newest)}},
            "analysisruns": [{"metadata": {"labels": {rollback.HASH: h}}, "status": {"phase": "Failed"}} for h in failed]}


class RollbackTest(unittest.TestCase):
    def test_a_new_image_with_the_same_version_goes_back_too(self):
        now, found = rollback.choose(state(replicaset(1), replicaset(2, image="app:2")))
        self.assertEqual((now["metadata"]["name"], found["spec"]["template"]["spec"]["containers"][0]["image"]), ("app:2-v1", "app:1"))

    def test_the_label_of_the_controller_does_not_go_into_the_patch(self):
        self.assertEqual(rollback.bare(replicaset(1))["metadata"]["labels"], {"app": "inventory"})

    def test_a_release_which_failed_its_analysis_is_skipped(self):
        found = rollback.choose(state(replicaset(1), replicaset(2, version="v2"), replicaset(3, version="v3"), failed=["app:1-v2"]))[1]
        self.assertEqual(rollback.revision(found), 1)

    def test_a_second_rollback_in_a_row_is_refused(self):
        # revision 1 ran, 2 was bad and left; going back made revision 1 the third
        with self.assertRaisesRegex(rollback.NoRollback, "just now"):
            rollback.choose(state(replicaset(2, version="v2", left=True), replicaset(3, version="v1"), replicaset(0, version="v0")))

    def test_after_the_next_release_the_one_left_behind_is_still_skipped(self):
        found = rollback.choose(state(replicaset(2, version="v2", left=True), replicaset(3), replicaset(4, version="v4")))[1]
        self.assertEqual(rollback.revision(found), 3)

    def test_a_named_revision(self):
        found = rollback.choose(state(replicaset(1), replicaset(2, version="v2"), replicaset(3, version="v3")), 1)[1]
        self.assertEqual(rollback.revision(found), 1)
        with self.assertRaisesRegex(rollback.NoRollback, "no revision 9"):
            rollback.choose(state(replicaset(1), replicaset(2, version="v2")), 9)

    def test_nothing_to_go_back_to(self):
        with self.assertRaisesRegex(rollback.NoRollback, "no earlier release"):
            rollback.choose(state(replicaset(1)))
        with self.assertRaisesRegex(rollback.NoRollback, "already runs"):
            rollback.choose(state(replicaset(1), replicaset(2)), 1)


if __name__ == "__main__":
    unittest.main()
