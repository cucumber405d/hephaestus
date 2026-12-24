#!/usr/bin/env python3
"""The order card for the first line of support: what happened to an order, what to tell the customer, whom to call.

    support.py <order id> [URL of Ordering]     default: http://localhost:8080

Reads GET /api/orders/{id}, status and history of the saga, and changes nothing. The answers are Russian, as all
documents of the project. Exit code: 0 nothing to do, 3 the engineers are needed, 1 the order was not found.
"""
import datetime
import json
import sys
import urllib.error
import urllib.request

PATIENCE = datetime.timedelta(minutes=5)   # a saga takes seconds; its longest step may wait 60 s for an answer
REASONS = {
    "credit limit exceeded": "превышен лимит покупателя",
    "not enough stock": "изделия нет на складе",
    "no courier in the region": "курьер туда не ездит",
}


def happened(order, event):
    return any(entry["entry"].startswith(f"← {event}") for entry in order["history"])


def card(order, now):
    """(lines of the card, whether the engineers are needed)"""
    placed = datetime.datetime.fromisoformat(order["history"][0]["at"].replace("Z", "+00:00"))
    late = now - placed > PATIENCE
    status, reason = order["status"], order["reason"] or ""
    pieces = ", ".join(f"{line['sku']} × {line['quantity']}" for line in order["lines"])
    lines = [f"Заказ {order['id']}: {pieces}, {order['amount']} €, покупатель {order['customerId']}"]
    # the money may have been taken: it was reserved, or the payment did not answer in time
    taken = happened(order, "PaymentReserved") or "timeout" in reason
    returned = happened(order, "PaymentRefunded")

    if status == "CONFIRMED":
        lines += ["Состояние: подтверждён, доставка назначена",
                  "Сказать: «Заказ принят, изделие отложено, доставка назначена.»"]
        return lines, False
    if status == "PENDING":
        lines.append("Состояние: ещё обрабатывается")
        if late:
            return lines + ["Сказать: «Заказ задержался, мы разбираемся и сообщим сами.»",
                            "Передать инженерам: заказ в работе дольше пяти минут"], True
        return lines + ["Сказать: «Заказ оформляется, это занимает до минуты.»"], False

    why = REASONS.get(reason, "мастерская не ответила вовремя" if "timeout" in reason else reason or "причина не записана")
    lines.append(f"Состояние: отклонён, {why}")
    if not taken:
        return lines + ["Сказать: «Заказ не оформлен, деньги не списывались.»"], False
    if returned:
        return lines + ["Сказать: «Заказ не оформлен, деньги уже возвращены.»"], False
    if late:
        return lines + ["Сказать: «Заказ не оформлен, возврат денег мы проверяем и сообщим сами.»",
                        "Передать инженерам: заказ отклонён, а возврата денег в истории нет"], True
    return lines + ["Сказать: «Заказ не оформлен, деньги возвращаются.»"], False


def main():
    if len(sys.argv) not in (2, 3):
        sys.exit(__doc__)
    url = sys.argv[2] if len(sys.argv) == 3 else "http://localhost:8080"
    try:
        with urllib.request.urlopen(f"{url}/api/orders/{sys.argv[1]}", timeout=10) as answer:
            order = json.load(answer)
    except urllib.error.HTTPError as error:
        print("Такого заказа нет. Попросить покупателя проверить номер." if error.code in (400, 404)
              else f"Ordering ответил {error.code}: передать инженерам")
        return 1 if error.code in (400, 404) else 3
    except OSError as error:
        print(f"Ordering не отвечает ({error}): передать инженерам")
        return 3
    lines, engineers = card(order, datetime.datetime.now(datetime.timezone.utc))
    print("\n".join(lines) + "\n\nИстория:")
    for entry in order["history"]:
        print(f"  {entry['at'][11:19]}  {entry['entry']}")
    return 3 if engineers else 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main())
