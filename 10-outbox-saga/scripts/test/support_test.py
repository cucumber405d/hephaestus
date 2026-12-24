#!/usr/bin/env python3
"""Tests of support.py. Run: python3 10-outbox-saga/scripts/test/support_test.py"""
import datetime
import pathlib
import sys
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))
import support  # noqa: E402

START = datetime.datetime(2026, 12, 25, 10, 0, tzinfo=datetime.timezone.utc)


def answer(status, *events, reason=None, minutes=0):
    history = [{"at": "2026-12-25T10:00:00.123456Z", "entry": "placed (choreography), 35.00 EUR"}]
    history += [{"at": "2026-12-25T10:00:01Z", "entry": f"← {event}"} for event in events]
    order = {"id": "7f", "customerId": "alice", "saga": "choreography", "status": status, "reason": reason, "amount": 35.00,
             "lines": [{"sku": "TONGS-01", "quantity": 1}], "history": history}
    lines, engineers = support.card(order, START + datetime.timedelta(minutes=minutes))
    return "\n".join(lines), engineers


class SupportTest(unittest.TestCase):
    def check(self, result, text, engineers):
        self.assertIn(text, result[0])
        self.assertEqual(result[1], engineers)

    def test_confirmed(self):
        self.check(answer("CONFIRMED", "PaymentReserved", "StockReserved", "DeliveryScheduled"), "доставка назначена", False)

    def test_declined_before_any_money_moved(self):
        self.check(answer("REJECTED", "PaymentDeclined (credit limit exceeded)", reason="credit limit exceeded", minutes=60),
                   "деньги не списывались", False)

    def test_out_of_stock_and_refunded(self):
        self.check(answer("REJECTED", "PaymentReserved", "StockUnavailable", "PaymentRefunded", reason="not enough stock", minutes=60),
                   "деньги уже возвращены", False)

    def test_a_refund_on_its_way_is_not_yet_a_problem(self):
        self.check(answer("REJECTED", "PaymentReserved", "StockUnavailable", reason="not enough stock"), "деньги возвращаются", False)

    def test_a_missing_refund_goes_to_the_engineers(self):
        self.check(answer("REJECTED", "PaymentReserved", "StockUnavailable", reason="not enough stock", minutes=6),
                   "возврата денег в истории нет", True)

    def test_a_timeout_at_the_payment_may_have_taken_the_money(self):
        self.check(answer("REJECTED", reason="timeout at step payment", minutes=6), "возврата денег в истории нет", True)

    def test_a_young_order_is_in_progress_and_an_old_one_is_stuck(self):
        self.check(answer("PENDING"), "оформляется", False)
        self.check(answer("PENDING", "PaymentReserved", minutes=6), "дольше пяти минут", True)


if __name__ == "__main__":
    unittest.main()
