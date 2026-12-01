---
status: accepted
date: 2026-11-30
decision-makers: Dmitry
scope: 17-workflow-orchestration
---

# ADR-0021: Шаги саги — activity в воркерах участников, своя task queue у каждого

## Контекст и проблема

Workflow живёт в Ordering. Шаг «зарезервировать оплату» можно выполнить activity в самом Ordering (HTTP-вызов
Payment) или activity, которую выполняет сам Payment, опрашивая свою очередь.

## Рассмотренные варианты

- **Activity-воркеры в участниках, очереди `payment`, `inventory`, `delivery`.**
- Activity в Ordering, которые зовут REST участников.
- Child workflow в каждом участнике.

## Решение

Выбраны **воркеры участников**: каждый сервис регистрирует реализацию своего интерфейса activity
(`@ActivityInterface(namePrefix = "Payment")`) на своей очереди. Ordering держит копии интерфейсов
(`workflow/participants`), совпадение имён и типов проверяет `RealServerIT` против настоящего сервера. Лежащий
участник — это просто необработанная очередь: шаг ждёт (Payment, Inventory) или упирается в дедлайн (Delivery,
30 с). Activity исполняется at-least-once, поэтому участники идемпотентны по `orderId` и помнят компенсацию,
пришедшую раньше действия (`Outcome.BLOCKED` — семантическая блокировка из 10).

### Последствия

- Хорошо: нет HTTP-клиентов, адресов и их ретраев; backpressure — очередь; участник не знает про Ordering.
- Плохо: контракт — Java-интерфейс, общий для двух сервисов (копия + тест вместо модуля контрактов); каждый
  участник зависит от Temporal SDK и сервера.
