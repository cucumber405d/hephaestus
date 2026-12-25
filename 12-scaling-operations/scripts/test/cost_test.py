#!/usr/bin/env python3
"""Tests of cost.py. Run: python3 12-scaling-operations/scripts/test/cost_test.py"""
import pathlib
import sys
import unittest

import yaml

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))
import cost  # noqa: E402

PRICES = {"cpu_hour": 1.0, "gib_hour": 0.0, "storage_gib_month": 2.0}
DAY = {"quiet": {"hours": 18, "orders_per_second": 1, "replicas": "min"},
       "peak": {"hours": 6, "orders_per_second": 9, "replicas": "max"}}
APP = """
kind: Deployment
metadata: {name: shop}
spec: {replicas: 2, template: {spec: {containers: [{name: app, resources: {requests: {cpu: %s, memory: 512Mi}}}]}}}
"""
SCALE = "kind: ScaledObject\nspec: {scaleTargetRef: {name: shop}, minReplicaCount: 1, maxReplicaCount: 5}\n"
BASE = """
apiVersion: postgresql.cnpg.io/v1
kind: Cluster
metadata: {name: shop-db}
spec: {instances: 2, storage: {size: 10Gi}, resources: {requests: {cpu: 250m, memory: 1Gi}}}
"""


def found(*texts):
    return cost.workloads([yaml.safe_load(t) for t in texts])


class CostTest(unittest.TestCase):
    def test_units(self):
        self.assertEqual((cost.cpu("250m"), cost.cpu(2), cost.gib("512Mi"), cost.gib("2Gi")), (0.25, 2.0, 0.5, 2.0))
        with self.assertRaises(ValueError):
            cost.gib("512M")

    def test_the_range_of_the_scaler_replaces_the_replicas(self):
        item = found(APP % "1", SCALE)["shop"]
        self.assertEqual((item["min"], item["max"], item["cpu"], item["gib"]), (1, 5, 1.0, 0.5))

    def test_a_deployment_without_a_scaler_stays_as_it_is(self):
        self.assertEqual(found(APP % "1")["shop"]["max"], 2)

    def test_the_month_weighs_the_parts_of_the_day(self):
        item = found(APP % "1", SCALE)["shop"]
        self.assertAlmostEqual(cost.month(item, DAY, PRICES), (0.75 * 1 + 0.25 * 5) * 720)
        self.assertAlmostEqual(cost.month(item, DAY, PRICES, "max"), 5 * 720)

    def test_a_database_pays_for_its_disk_too(self):
        item = found(BASE)["shop-db"]
        self.assertAlmostEqual(cost.month(item, DAY, PRICES), 2 * 0.25 * 720 + 2 * 10 * 2.0)

    def test_a_container_without_requests_has_no_price(self):
        with self.assertRaisesRegex(ValueError, "app"):
            found((APP % "1").replace("cpu: 1, ", ""))

    def test_orders(self):
        self.assertEqual(cost.orders_per_month(DAY), (18 * 1 + 6 * 9) * 3600 * 30)


if __name__ == "__main__":
    unittest.main()
