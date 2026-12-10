# 17 — архитектура

## Сервисы и очереди

```mermaid
flowchart LR
    client([Клиент]) -->|REST /api/orders| ordering
    subgraph ordering[Ordering]
        rest[REST + OrderService] --> db1[(ordering DB)]
        rest -->|start / signal / query| client2[WorkflowClient]
        worker1[Worker: очередь ordering<br/>OrderWorkflow, DigestWorkflow<br/>OrderingActivities]
    end
    client2 --> temporal[(Temporal server<br/>история, таймеры, очереди)]
    worker1 <-->|poll| temporal
    payment[Payment<br/>Worker: очередь payment] <-->|poll| temporal
    inventory[Inventory<br/>Worker: очередь inventory] <-->|poll| temporal
    delivery[Delivery<br/>Worker: очередь delivery] <-->|poll| temporal
    payment --> db2[(payment DB)]
    inventory --> db3[(inventory DB)]
    delivery --> db4[(delivery DB)]
```

Сервисы никогда не вызывают друг друга и не знают адресов друг друга: каждый опрашивает свою **task queue**
(long poll gRPC). Workflow живёт в Ordering, его шаги — activity, которые Temporal кладёт в очередь участника.
Контракт — Java-интерфейсы activity с `namePrefix` (`Payment`, `Inventory`, `Delivery`, `Ordering`); Ordering
держит их копии в `workflow/participants`, `RealServerIT` проверяет совпадение имён против настоящего сервера.

Слои (ArchUnit): `domain` — чистая Java; `application` — порты и сервисы, без `io.temporal`; `workflow` — код
Temporal, детерминированный (без Spring, JDBC, `Clock`, `Random`, `Thread`, `Instant.now`, `UUID.randomUUID`);
`adapter.in` (REST, activity-реализации, рескьюер), `adapter.out` (JDBC, `WorkflowClient`, Schedule).

## Сага

```mermaid
sequenceDiagram
    participant O as OrderWorkflow
    participant T as Temporal
    participant P as payment
    participant I as inventory
    participant D as delivery
    O->>T: push компенсацию refund, schedule Payment.reserve
    T->>P: activity task
    P-->>T: ok
    O->>T: push release, schedule Inventory.reserve
    T->>I: activity task
    I-->>T: StockUnavailable (non-retryable)
    Note over O: бизнес-отказ: компенсация шага снята
    O->>T: detached scope: Payment.refund (ретраи до успеха)
    T->>P: activity task
    O->>T: record REJECTED
```

- **Компенсация кладётся до шага.** Таймаут или отмена бросают шаг «в полёте» (`ABANDON`): его действие могло
  случиться — компенсируем и его. Безопасно, потому что участник помнит компенсацию, пришедшую раньше действия,
  и потом действие не выполнит (`Outcome.BLOCKED`, семантическая блокировка из 10).
- **Бизнес-отказ** (`PaymentDeclined`, `StockUnavailable`, `DeliveryFailed` — `doNotRetry`) точно ничего не
  изменил: его компенсация снимается.
- **Технический сбой** ретраится (1 с, ×2, до 30 с). Payment и Inventory без дедлайна — ждут возвращения
  воркера; Delivery — `scheduleToClose` 30 с → `REJECTED: timeout at step delivery`. Дедлайн, истекший между
  неудачными попытками, приходит как последняя ошибка с `RetryState.TIMEOUT` — это тоже таймаут.
- **Компенсации** — в обратном порядке, в detached `CancellationScope` (отмена их не прерывает), ретраи без
  ограничения: если участник лежит, сага ждёт его, статус остаётся `PENDING` (e2e, сценарий 6).
- **Отмена** — update `cancelOrder`: валидатор пропускает только `PENDING` и только один раз (иначе 409), обработчик
  отменяет scope шагов; дальше как при таймауте. Заказ без workflow — signal-with-start `cancel`.
  Пока идут компенсации отказа, `live()` показывает `REJECTING` и отмена получает 409: заказ уже решён (глобальное
  ревью, пункт 9). Это состояние только запроса — в базе `PENDING` до `REJECTED`.

## Шаг получения

```mermaid
gantt
    dateFormat X
    axisFormat %s
    title После CONFIRMED (дни; в e2e — секунды)
    section v1
    ждём подтверждения           :a1, 0, 7
    напоминание 1                :milestone, 7, 0
    ждём до автозакрытия         :a2, 7, 14
    section v2 (getVersion second-reminder)
    ждём подтверждения           :b1, 0, 7
    напоминание 1                :milestone, 7, 0
    ждём                         :b2, 7, 10.5
    напоминание 2                :milestone, 10.5, 0
    ждём до автозакрытия         :b3, 10.5, 14
```

`Workflow.await(duration, condition)` — durable-таймер: переживает рестарт воркера и сервера, в истории это
`TimerStarted`/`TimerFired`. REST подтверждает получение update'ом `receive` (валидатор: только `CONFIRMED`, иначе 409); сигнал
`confirmReceipt` оставлен для совместимости с историями v1 и тоже игнорируется вне `CONFIRMED`.
Query `live` отдаёт `status`, `step`, `waitingUntil`, `reminders` — и у закрытого workflow (replay на воркере).
Длительности приходят во входе workflow (`OrderInput`), не из конфигурации: код workflow не читает окружение.

## Старт и сводка

- `POST /api/orders` в одной транзакции пишет заказ (уникальный `Idempotency-Key`), потом стартует workflow
  `order-<id>` (`REJECT_DUPLICATE`, conflict policy `FAIL`; `AlreadyStarted` = успех). Упал старт — заказ
  `PENDING` без саги; **рескьюер** раз в 30 с стартует такие (старше минуты).
- Schedule `orders-digest` (ежедневно 06:00 UTC) запускает `DigestWorkflow` → activity считает заказы, ждущие
  подтверждения дольше `ORDERS_DIGEST_OLDER_THAN` (3d), строка в `digest`. Ordering создаёт Schedule при старте
  идемпотентно; `POST /admin/digests/trigger` — вне расписания.

## Платформа

```mermaid
flowchart LR
    gw[Envoy Gateway] -->|wf.localtest.me| ordering
    gw -->|temporal.localtest.me| web[temporal-web]
    subgraph ns[hephaestus-17]
        ordering & payment & inventory & delivery --> fe[temporal-frontend:7233]
        fe --> hist[history] & match[matching] & wrk[worker]
        hist & match --> tdb[(CNPG temporal-db<br/>temporal, temporal_visibility)]
        ordering & payment & inventory & delivery --> wdb[(CNPG wf-db<br/>4 базы)]
    end
```

Два Argo CD Application за флагом `workflowOrchestration`: `temporal-17` — официальный чарт 1.8.0
(multi-source: чарт + `k8s/temporal/values.yaml` из репо; schema job чарта — PreSync-хук; namespace `default`
регистрирует чарт) и `workflow-orchestration` — `k8s/` (базы, сервисы, маршруты). В Compose вместо этого — dev
server CLI с SQLite на томе.
