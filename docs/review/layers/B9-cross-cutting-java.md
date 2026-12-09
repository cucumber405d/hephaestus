# B9 — Cross-cutting Java (01-03, 06-19)

Tooling note: this session had no Grep/Glob tools; read-only `grep`/`find`/`sed`/`cat` via Bash were used instead
(no builds, no network, no writes outside this file).

## Findings

### Important

**I1. CROSS-CUTTING — Saga consumers drop a message after ~3 s of failure (no DLT, offset committed)**

Places (identical bean, `new DefaultErrorHandler(new FixedBackOff(1_000, 3))`, no recoverer):
- `10-outbox-saga/ordering/src/main/java/de/ibikus/appa/hephaestus/outboxsaga/ordering/messaging/KafkaErrorHandling.java:19`
- `10-outbox-saga/payment/src/main/java/de/ibikus/appa/hephaestus/outboxsaga/payment/messaging/KafkaErrorHandling.java:19`
- `10-outbox-saga/inventory/src/main/java/de/ibikus/appa/hephaestus/outboxsaga/inventory/messaging/KafkaErrorHandling.java:19`
- `10-outbox-saga/delivery/src/main/java/de/ibikus/appa/hephaestus/outboxsaga/delivery/messaging/KafkaErrorHandling.java:19`
- `11-observability/ordering/src/main/java/de/ibikus/appa/hephaestus/observability/ordering/messaging/KafkaErrorHandling.java:19`
- `11-observability/payment/src/main/java/de/ibikus/appa/hephaestus/observability/payment/messaging/KafkaErrorHandling.java:19`
- `11-observability/inventory/src/main/java/de/ibikus/appa/hephaestus/observability/inventory/messaging/KafkaErrorHandling.java:19`
- `11-observability/delivery/src/main/java/de/ibikus/appa/hephaestus/observability/delivery/messaging/KafkaErrorHandling.java:19`

What is wrong: three retries one second apart, then the default recoverer logs and the container commits past the
record (`ack-mode: record`). The handlers (`PaymentHandler.handle`, `OrderService.onEvent/onReply`, …) are
`@Transactional` JDBC work, so any transient DB problem longer than ~3 s turns into a permanently lost saga step.
The javadoc says "logged and skipped" on purpose, but the reason given ("business failures are messages, not
exceptions") does not cover infrastructure failures, which are exactly what reaches this handler.

Scenario: choreography order; PostgreSQL of Ordering restarts / fails over for 5 s while `DELIVERY_SCHEDULED`
arrives → 3 attempts fail on `CannotGetJdbcConnectionException` → offset committed, event gone → order stays
`PENDING` forever while payment and stock are reserved. Choreography has no timeout to rescue it
(`SagaTimeouts` → `OrderService.timeouts()` only scans orchestration sagas: 10 `OrderService.java:148-158`, 11
`OrderService.java:163`). Same for Payment/Inventory/Delivery losing `ORDER_PLACED`/`PAYMENT_RESERVED`, etc.
The repo's own later review names this defect: `14-contracts-grpc/ordering/.../KafkaErrorHandling.java:23-24`
("Spring Kafka's default retries … a database restart of a few seconds would silently drop an outcome (review I3)"),
fixed in 13-16 with long exponential back-off + `<topic>.DLT` — but 10 and 11 were not updated.

Fix: same as 13-16 — `ExponentialBackOff` with `maxElapsedTime` (minutes) + `DeadLetterPublishingRecoverer`;
keep `IllegalArgumentException` (unreadable) not-retryable → DLT. Or, minimally, document in 10's
learning-notes that infrastructure failures > 3 s lose saga steps.

**I2. CROSS-CUTTING — Non-idempotent supplier HTTP call inside a DB transaction that holds row locks**

Places (`supply(id)`: `select … for update` on `work_order` and `material`, then `supplier.order(...)`, then
`stock.add/take` + `materialReady`, all in one transaction — the caller's `@Transactional request(...)` from the
Kafka listener, or `TransactionTemplate` in the retry scheduler):
- `13-modular-monolith/modular/src/main/java/de/ibikus/appa/hephaestus/monolith/modular/forge/internal/Forge.java:64-101` (call at :81)
- `13-modular-monolith/forge-service/src/main/java/de/ibikus/appa/hephaestus/monolith/forge/application/WorkOrders.java:47-54` (call at :54)
- `14-contracts-grpc/forge-service/src/main/java/de/ibikus/appa/hephaestus/contracts/forge/application/WorkOrders.java:62-86` (call at :69)
- `15-cdc-debezium/forge-service/src/main/java/de/ibikus/appa/hephaestus/cdc/forge/application/WorkOrders.java:62-69`
- `16-cqrs-event-sourcing/forge-service/src/main/java/de/ibikus/appa/hephaestus/es/forge/application/WorkOrders.java:91-100`
- lock queries: `*/forge-service/.../adapter/out/persistence/JdbcMaterialStock.java:18`, `JdbcWorkOrderStore.java:54` (13, 14, 15)

What is wrong: the supplier order (`POST /lieferant/bestellung`, no idempotency key) is a side effect outside the
transaction. If the transaction rolls back after the supplier answered `GELIEFERT`, the delivery is lost locally
and the next retry orders again. Meanwhile the `material` row lock is held for up to `supplier.timeout` (2 s), so
all work orders for the same material — Kafka intake and the retry scheduler — serialize behind the slowest
supplier answer.

Scenario: supplier replies `GELIEFERT 5`; then the commit fails (DB connection reset, pod SIGKILLed during
rollout, or in 13-modular the outbox insert of the event fails) → `material.on_hand` never increased, work order
still `PLANNED`/not ready → `SupplyRetryScheduler` (10 s) calls `supply` again → supplier delivers/bills a second
batch. Doc tension: 13 `docs/learning-notes.md:5-6` lists "HTTP-вызов внутри транзакции" as one of the legacy
defects, and `docs/legacy-to-modular.md:10` presents the modular version as the cure; the cure removed the
*order* transaction around the call and added a timeout, but the call is still inside a (Forge) transaction with
locks — and 06 (`OrderService.java:33-37`) explicitly teaches "the remote call must not hold a database transaction".

Fix: split into tx1 (lock, compute shortfall, persist a supply request with an id, commit), the HTTP call with that
id as idempotency key outside any transaction, tx2 (record delivery, take stock, mark ready). Or, if kept for
simplicity, state the trade-off explicitly in 13's learning-notes / ADR-0010 so the textbook does not present it as
fixed.

### Minor

**M1. CROSS-CUTTING — Duplicate-command test can pass before the duplicate is consumed**
- `10-outbox-saga/payment/src/test/java/de/ibikus/appa/hephaestus/outboxsaga/payment/PaymentIT.java:73-82`
- `11-observability/payment/src/test/java/de/ibikus/appa/hephaestus/observability/payment/PaymentIT.java:97-106`

Sends the same command twice, waits until *at least one* reply exists (`replies()` → `await(... !isEmpty())`),
then asserts `containsExactly(PAYMENT_RESERVED)` and `reserved == 100`. The second copy may still be unprocessed.
Scenario: a regression removes the `processed.firstTime(...)` check → second reservation and second reply happen
~100 ms later → test still green most runs (nondeterministic detection). Fix: after the duplicates send a marker
message for the same key (same partition, processed in order) and wait for its reply, or await the `levers`
duplicate counter / `processed_message` row before asserting.

**M2. CROSS-CUTTING — Negative "ignored" test has no barrier, cannot fail reliably**
- `10-outbox-saga/payment/src/test/java/de/ibikus/appa/hephaestus/outboxsaga/payment/PaymentIT.java:136-144`
- `11-observability/payment/src/test/java/de/ibikus/appa/hephaestus/observability/payment/PaymentIT.java:160-168`

Sends an orchestration-style `ORDER_PLACED`, then immediately `read(...)` (stops after ~0.5 s of quiet) and
`payments.status(...)` → both are empty simply because the listener has not run yet. Scenario: `relevant()` breaks
and Payment reacts to the wrong style → reaction arrives after the assertions → green. Fix: same marker-message
barrier as M1.

**M3. CROSS-CUTTING — Outbox assertion counts the whole table**
- `10-outbox-saga/payment/src/test/java/de/ibikus/appa/hephaestus/outboxsaga/payment/PaymentIT.java:147-157`
- `11-observability/payment/src/test/java/de/ibikus/appa/hephaestus/observability/payment/PaymentIT.java:171-181`

`count(*) … where completion_date is not null` is `> 0` thanks to earlier tests in the shared context (passes even
if this command bypassed the outbox). Run alone, the Kafka probe can see the record before Modulith marks the
publication complete (completion happens after the send future) → possible flaky failure. Fix: filter on this
order's id in `serialized_event` and `await` the completion.

**M4. CROSS-CUTTING — Saga timeout sweep is one unbounded transaction**
- `10-outbox-saga/ordering/src/main/java/de/ibikus/appa/hephaestus/outboxsaga/ordering/orders/OrderService.java:149-158` + `saga/Sagas.java:58-63`
- `11-observability/ordering/src/main/java/de/ibikus/appa/hephaestus/observability/ordering/orders/OrderService.java:163-` + `saga/Sagas.java:70-`

`timeouts()` locks *all* overdue sagas (`for update skip locked`, no `LIMIT`) and handles them in one transaction.
Scenario: after Kafka/participant outage hundreds of sagas are overdue; one `apply()` throws (e.g. outbox/DB error)
→ the whole batch rolls back every second, and replies for all those orders block on the row locks meanwhile.
Fix: `LIMIT n` and one transaction per saga (`TransactionTemplate`), as 13-16 already do in
`retryWaitingForMaterial()`.

## Checked and found consistent (no finding)

- HTTP client timeouts: every outbound RestClient sets connect + read timeout (06/07/19 `InventoryClientConfiguration`,
  08 `SupplierClientConfiguration`, 13-16 `HttpSupplier`, 13 `HttpMonolithWorkOrders`, `HttpSupplierGateway`);
  gRPC calls set a per-call deadline (14-16 `GrpcQuoteClient:31`).
- Error mapping: 06/07/08/09/19 map 409/404/422 to domain errors, 5xx/IO/timeout to 503 + Retry-After, other 4xx to
  500; catch-all handler hides internals. 07 also maps `OAuth2AuthorizationException` to 503.
- Retries: 19 Resilience4j retries only "cannot answer now", reservations idempotent per order id; 08 mechanisms
  bounded; 13-16 Kafka back-off bounded + DLT.
- Idempotent consumers: 10/11 `ProcessedMessages` (insert … on conflict in the handling tx), 14-16
  `ForgeServiceOutcomes` inbox table in the same tx.
- Secrets: no secret values in `application*.yaml` (env placeholders only), no logging of passwords/tokens/secrets,
  actuator exposure limited (`health,info,runtime` / `health,prometheus,faults`).
- Testcontainers: pinned images (`postgres:17`, `apache/kafka:4.2.2`, `redis:8-alpine`, `toxiproxy:2.12.0`),
  `@ServiceConnection` beans; polling helpers use deadlines, not bare sleeps.

## Phase A candidates

None in this layer (all Phase A items are scripts, CI, manifests or docs).

## Declined to judge

- 07 OAuth2 token endpoint timeout: `clientCredentialsManager` (`07-security/ordering/.../InventoryClientConfiguration.java:67-74`)
  uses Spring Security's default token response client, which builds its own RestClient, apparently without the
  connect/read timeouts of the Inventory client. A hanging token endpoint could block order placement at token
  renewal. Whether Boot 4 applies `spring.http.clients.*` defaults to that client needs a run.
- 13-16 `DefaultErrorHandler` back-off up to 5 min with 10 s max interval vs `max.poll.interval.ms` (default 5 min):
  recent Spring Kafka avoids rebalances during long back-offs, but confirm with a real run (DB down > 5 min).
- 08 `SupplyResilienceIT` / `Resilience4jSupplierOffersTest` fixed sleeps (2200 ms / 400 ms) against breaker open
  intervals: margins look adequate, flakiness on slow CI only measurable by running.

## Coverage

Read fully: 10 payment (handler, listener, messaging/*, application.yaml, PaymentIT, Probe, Containers),
10 ordering `OrderService`, `KafkaErrorHandling`, `OutboxConfiguration`; 11 ordering `OutboxRelay`;
06 ordering `ProblemDetailsAdvice`, `InventoryHttpAdapter`, `OrderService`; 19 ordering
`InventoryClientConfiguration`, `ResilientInventoryClient` (part); 07 ordering `InventoryClientConfiguration`;
13 modular `Forge` (part), `KafkaErrorHandling`; 14 forge `WorkOrders`, `HttpSupplier`, application.yaml;
14 ordering `GrpcQuoteClient`, `ForgeServiceOutcomes`, `KafkaErrorHandling`; 02 catalog `JdbcIdempotencyStore`,
`ItemService.create`; 17 `OrderWorkflowImpl` activity options.
Sampled by grep across all Java subprojects (01-03, 06-19): HTTP/gRPC client construction and timeouts, Kafka
listener/error-handler/consumer config, `@Transactional` placement, `@Scheduled` jobs, exception handlers, secret
keys and logging, actuator exposure, Testcontainers images, `Thread.sleep` and timing assertions in tests;
md5/diff comparison of 10/11 duplicated classes.
Not read: 01, 03, 18 beyond grep; 09 notification and 16 projections beyond error-handling config; 17 activities.
