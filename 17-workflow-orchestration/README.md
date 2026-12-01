# 17-workflow-orchestration — сага 10 как durable workflow в Temporal

Тот же заказ, что в 10 (Ordering → Payment → Inventory → Delivery, компенсации в обратном порядке), но без своей
таблицы саги, outbox, Kafka и таймеров-поллеров: процесс — это **Java-код workflow**, который **Temporal** хранит
как историю событий и при сбое восстанавливает replay'ем. Участники — **activity-воркеры** на своих task queue.
После `CONFIRMED` workflow ждёт **человека**: подтверждение получения (signal), напоминание через 7 дней и
автозакрытие через 14 — на durable-таймерах. Вторая версия логики (второе напоминание) выкатывается через
`Workflow.getVersion`, защищена **replay-тестами** на записанных историях v1.

| Что | Где |
|---|---|
| Сага как код, компенсации, таймаут шага | `ordering/.../workflow/OrderWorkflowImpl`, [ADR-0020](../docs/adr/0020-orchestration-engine-temporal.md) |
| Участники как activity-воркеры, семантическая блокировка | `*/adapter/in/temporal`, `JdbcPaymentLedger` (`BLOCKED`), [ADR-0021](../docs/adr/0021-activities-in-participant-workers.md) |
| Человеческий шаг: signal, query, таймеры | `confirmReceipt`, `live`, `awaitReceipt` |
| Идемпотентный старт, рескьюер | `TemporalOrderFlows` (`REJECT_DUPLICATE`), `StalePendingRescuer` |
| Версионирование и replay | `WorkflowVariant`, `ReplayTest`, `src/test/resources/histories`, [ADR-0022](../docs/adr/0022-workflow-versioning-getversion-replay.md) |
| Расписание (сводка) | `DigestWorkflow`, Schedule `orders-digest`, `GET /admin/digests` |

**Главное для собеседования:** [`scripts/drills.sh`](scripts/drills.sh) — `kill -9` Ordering и рестарт сервера
Temporal посреди саг (ничего не теряется), лежащие участники (ждём / таймаут + компенсации), шаг получения на
секундах, нагрузка, и живое обновление: v1 → v2 с `getVersion` и то же изменение без него. Цифры и выводы — в
[learning-notes](docs/learning-notes.md).

**Документы:** [start](docs/start.md) — команды; [architecture](docs/architecture.md) — сервисы, очереди,
последовательность саги, шаг получения, платформа; [learning-notes](docs/learning-notes.md) — учения, 10 против 17,
детерминизм, Temporal против Camunda 8.
