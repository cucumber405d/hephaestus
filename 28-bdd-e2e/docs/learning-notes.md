# 28-bdd-e2e — заметки

## Соответствие: строка `ok` в bash ↔ сценарий

Правило: каждая проверка старого `e2e.sh` есть в Gherkin с той же силой (тот же код, заголовок, число, граница
времени). Где BDD проверяет больше — отмечено.

### 06-service-communication

| `e2e.sh` (`ok …`) | Сценарий (`06-service-communication/e2e/features`) |
|---|---|
| stack ready behind the gateway | `scripts/stack-up.sh` (общий для обоих путей) |
| v1: available only, Deprecation header (+ `X-Gateway: hephaestus`) | 01 «Version 1 is deprecated…»: 200, `available`=10, нет `onHand`, `Deprecation`, `X-Gateway: hephaestus` |
| v2: onHand/reserved/available (`grep onHand:10`) | 01 «Version 2 shows the whole stock»: 200, `onHand`=10 |
| v3: 400 | 01 «An unsupported version is refused»: 400 |
| POST /api/orders 201, GET … CONFIRMED | 02 «An order is confirmed…»: 201, GET по `Location` 200, `status`=CONFIRMED |
| availability 10 -> 8 | 02 там же: 10 до заказа (в bash — неявно), 8 после |
| out of stock: 409 insufficient-stock (назван SKU) | 02 «An article out of stock»: 409, в теле `"sku":"TONGS-01"` |
| unknown SKU: 422 | 02 «An unknown article»: 422 |
| internal reservation API: 404 at the gateway | 02 «The internal reservation API is hidden»: 404 |
| 503 inventory-unavailable with Retry-After in Ns (≤ 5) | 03: 503, `Retry-After: 5`, вызов ≤ 5 с; Inventory запускается обратно и при падении сценария |

### 10-outbox-saga

| `e2e.sh` (`ok …`) | Сценарий (`10-outbox-saga/e2e/features`) |
|---|---|
| stack ready | `scripts/stack-up.sh` (общий для обоих путей) |
| `<style>`: CONFIRMED | 01 Outline × 2 стиля: CONFIRMED ≤ 30 с |
| `<style>`: REJECTED at payment, no compensation needed | 02 «Over the credit limit…» × 2: REJECTED ≤ 30 с, reason «credit limit exceeded» |
| `<style>`: REJECTED at stock, payment refunded | 02 «Out of stock…» × 2: REJECTED, история содержит PaymentRefunded |
| `<style>`: REJECTED at delivery, stock released and payment refunded | 02 «Delivery fails…» × 2: REJECTED, StockReleased, PaymentRefunded; сбои снимаются и при падении |
| `<style>`: re-sent first message recognised as duplicate | 03 Outline × 2: счётчик дубликатов Payment растёт ≤ 15 с, заказ остаётся CONFIRMED |
| orders accepted (202) while Kafka is down | 04: оба заказа 202 (шаг заказа требует 202) |
| outbox holds N unsent publication(s) (≥ 2) | 04: ≥ 2 неотправленных публикаций в `event_publication` |
| both sagas completed after Kafka came back | 04: оба CONFIRMED ≤ 120 с; Kafka запускается и при падении сценария |
| orchestration: timeout at delivery -> REJECTED | 05: REJECTED ≤ 90 с, reason «timeout at step delivery» |
| choreography: still PENDING | 05: заказ хореографии всё ещё PENDING |
| choreography completed late; late delivery cancelled | 05: хореография CONFIRMED ≤ 60 с, у оркестрации в истории DeliveryCancelled |

BDD печатает историю саги только при падении (в сообщении ожидания), bash — всегда.
