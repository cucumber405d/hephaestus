# 17-workflow-orchestration Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The order saga of 10 (payment → inventory → delivery with compensations) runs on Temporal: workflow in Ordering, activities in the participant services on their own task queues, plus a long human step (receipt signal, reminder, auto-close), cancellation, queries, a schedule, and workflow versioning with replay tests and a live upgrade drill.

**Architecture:** Four Spring Boot services copied from 10 without Kafka, outbox and choreography. Each runs a Temporal worker through the Spring Boot starter: Ordering hosts `OrderWorkflow`, `DigestWorkflow` and `OrderingActivities` on queue `ordering`; Payment, Inventory, Delivery host their activities on queues `payment`, `inventory`, `delivery`. The workflow is plain Java in a Spring-free package; Temporal stays an adapter.

**Tech Stack:** Java 25, Spring Boot 4.1.2, Temporal Java SDK + `temporal-spring-boot-starter` (≥ 1.34.0, pinned in Task 1), `temporal-testing` (`TestWorkflowEnvironment`, `WorkflowReplayer`), JDBC (`JdbcClient`), Flyway, PostgreSQL 17, Testcontainers 2, ArchUnit, Compose with the Temporal CLI dev server, CNPG + Temporal Helm chart 1.x + Argo CD.

**Spec:** `17-workflow-orchestration/docs/superpowers/specs/2026-11-30-17-workflow-orchestration-design.md`

## Global Constraints

- Packages `de.ibikus.appa.hephaestus.wf.<module>`; artifacts `wf-*` (parent `workflow-orchestration`); images `hephaestus/wf-<module>` (`:jib` locally, `sha-<7>` in GHCR).
- Task queues: `ordering`, `payment`, `inventory`, `delivery`; Temporal namespace `default`.
- Workflow id `order-<orderId>`; schedule id `orders-digest`; version change id `second-reminder`.
- Order statuses: `PENDING`, `CONFIRMED`, `REJECTED`, `CANCELLED`, `RECEIVED`, `CLOSED`.
- Business rules as 10: limits alice 1000.00 / bob 50.00 / others 500.00 EUR; stock ANVIL-01 10, HAMMER-01 25, TONGS-01 0; prices ANVIL-01 120.00, HAMMER-01 35.00, TONGS-01 18.50; Delivery refuses customers in lever `failCustomers`; levers `/admin/faults {failCustomers, transientFailures, delayMs}`.
- Business refusals are non-retryable `ApplicationFailure` with types `PaymentDeclined`, `StockUnavailable`, `DeliveryFailed`; technical failures are retried.
- Activity timeouts: all `startToClose = 10 s`; delivery `scheduleToClose = 30 s`; payment and inventory without `scheduleToClose`.
- Receipt defaults: `reminderAfter = 7d`, `autoCloseAfter = 14d` (config `orders.receipt.reminder-after`, `orders.receipt.auto-close-after`), passed into the workflow input; v2 adds a second reminder at `(reminderAfter + autoCloseAfter) / 2`.
- Workflow package `..ordering.workflow..` must not depend on Spring, JDBC, `java.time.Clock`, `java.util.Random`, `Thread`, `java.time.Instant.now`/`LocalDateTime.now` (ArchUnit).
- Compose ports: ordering 18080, payment 18081, inventory 18082, delivery 18083, Temporal frontend 17233, Temporal UI 18233; one PostgreSQL with a database per service (as 10).
- Platform: namespace `hephaestus-17`, hosts `wf.localtest.me` (Ordering API) and `temporal.localtest.me` (UI), Argo app `workflow-orchestration` + Temporal app, flag `workflowOrchestration: false`.
- No Kafka, no outbox, no choreography; no child workflows, continue-as-new, Nexus, worker versioning in code.
- Comments/YAML/scripts in English; `docs/` in Russian; every commit carries `impacts/impact_<Europe/Berlin timestamp>.md` (YAML name/description, RU+EN).
- Builds are run by Dmitry (`./mvnw -f 17-workflow-orchestration/pom.xml verify`); scripts set `MSYS_NO_PATHCONV=1` only inside `compose()`; scripts committed 100755; Windows python output piped through `tr -d '\r'`.

## Review Focus

1. `POST /receipt` before the order is `CONFIRMED` (saga still running) → `409`, and a receipt signal that reaches the workflow early is ignored, not remembered for later (Task 5).
2. `POST /cancel` on a `REJECTED`, `CANCELLED`, `RECEIVED` or `CLOSED` order, or twice → `409`, nothing compensated twice (Task 5).
3. The same `Idempotency-Key` sent twice in parallel → one order, one workflow, both answers carry the same id (Task 6).
4. A compensation activity failing transiently (worker down, lever `transientFailures`) → retried until it succeeds; the order still ends `REJECTED`/`CANCELLED` with zero reservations (Task 4).
5. An order with an unknown SKU or quantity < 1 → `400` from the API, no workflow started (Task 4).

---

### Task 1: Scaffold and Payment worker

**Files:**
- Create: `17-workflow-orchestration/pom.xml` (parent `hephaestus-parent`, artifact `workflow-orchestration`, modules `ordering`, `payment`, `inventory`, `delivery`; property `temporal.version`; Jib plugin management copied from 10; `io.temporal:temporal-bom` imported if published, else versions on each dependency).
- Create: `payment/` — `pom.xml` (starter webmvc, jdbc, flyway, postgresql, actuator, `temporal-spring-boot-starter`; test: `temporal-testing`, testcontainers-postgresql, archunit), `PaymentApplication`, `domain/Payments` rules (copy of 10's `Payments` without Modulith; `Outcome RESERVED|DECLINED`), `application/PaymentService`, `adapter/in/temporal/PaymentActivitiesImpl`, `adapter/in/web/AdminController` + `Faults` + `Levers` (copy of 10), `db/migration/V1__payment.sql` (10's schema without `processed_message`), `application.yaml` (`spring.temporal.connection.target: ${TEMPORAL_TARGET:localhost:7233}`, worker on queue `payment`, Flyway `default-schema: public`).
- Create: `payment/.../api/PaymentActivities.java`, `PaymentRequest.java` (the activity contract; copied into Ordering in Task 4).
- Test: `payment/src/test/.../PaymentActivitiesIT.java`, `PaymentArchitectureTest.java`.

**Interfaces:**
- Produces:
  - `@ActivityInterface(namePrefix = "Payment") interface PaymentActivities { void reserve(PaymentRequest request); void refund(PaymentRequest request); }`
  - `record PaymentRequest(UUID orderId, String customerId, BigDecimal amount)`
  - `reserve` throws `ApplicationFailure.newNonRetryableFailure(reason, "PaymentDeclined")` for "credit limit exceeded" or "payment provider refused (injected)"; lever `transientFailures = n` throws a retryable `IllegalStateException` for the next n calls.

- [ ] **Step 1:** Pin versions: newest `temporal-spring-boot-starter` on Maven Central ≥ 1.34.0 (record it and the matching `temporalio/temporal` CLI image tag in the ledger; the starter's Spring Boot 4 artifact name is checked in its docs — Ruling if it differs from `temporal-spring-boot-starter`).
- [ ] **Step 2: Failing tests** in `PaymentActivitiesIT` (Testcontainers PostgreSQL; activity called directly through `TestActivityEnvironment` with the Spring bean as implementation):
  - `reserveWithinLimitReservesOnce` — alice 120.00 twice for one order → `reserved("alice") == 120.00`.
  - `reserveOverLimitIsNonRetryableDecline` — bob 120.00 → `ActivityFailure` whose cause is `ApplicationFailure` with type `PaymentDeclined`, `isNonRetryable()`.
  - `refundBeforeReserveBlocksLateReserve` — refund then reserve for a new order → reserve is a no-op, `reserved` unchanged, `status == REFUNDED`.
  - `transientLeverFailsThenSucceeds` — lever `transientFailures=2` → first two calls throw a non-`ApplicationFailure`, third reserves.
- [ ] **Step 3:** `PaymentArchitectureTest`: `domain` depends only on `java..`; `application` not on `adapter..`; `io.temporal..` only in `adapter..` and `api..`.
- [ ] **Step 4 (Dmitry):** `./mvnw -f 17-workflow-orchestration/pom.xml -pl payment -am verify` → FAIL, then implement, → BUILD SUCCESS.
- [ ] **Step 5:** Commit `feat(17): scaffold and Payment as a Temporal worker`.

### Task 2: Inventory worker

**Files:** `inventory/` as Task 1: 10's stock rules (all lines or nothing, release returns, release before reserve blocks), `V1__inventory.sql` (10's seed: ANVIL-01 10, HAMMER-01 25, TONGS-01 0), `api/InventoryActivities`, `StockRequest`, `Line`.

**Interfaces:**
- Produces: `@ActivityInterface(namePrefix = "Inventory") interface InventoryActivities { void reserve(StockRequest request); void release(StockRequest request); }`, `record StockRequest(UUID orderId, List<Line> lines)`, `record Line(String sku, int quantity)`; refusal type `StockUnavailable` ("out of stock: TONGS-01").

- [ ] **Step 1: Failing tests** `InventoryActivitiesIT`: `reserveAllLinesOrNothing` (ANVIL-01×2 + TONGS-01×1 → `StockUnavailable`, ANVIL-01 still 10), `reserveTwiceTakesOnce`, `releaseBeforeReserveBlocksLateReserve`, `releaseGivesStockBack`; architecture test as Task 1.
- [ ] **Step 2 (Dmitry):** `-pl inventory -am verify` FAIL → implement → PASS. Commit `feat(17): Inventory as a Temporal worker`.

### Task 3: Delivery worker

**Files:** `delivery/` as Task 1: schedule/cancel per order, cancel before schedule blocks a late schedule, lever `failCustomers` → `DeliveryFailed` ("no courier in the region"), `api/DeliveryActivities`, `DeliveryRequest`.

**Interfaces:**
- Produces: `@ActivityInterface(namePrefix = "Delivery") interface DeliveryActivities { void schedule(DeliveryRequest request); void cancel(DeliveryRequest request); }`, `record DeliveryRequest(UUID orderId, String customerId)`.

- [ ] **Step 1: Failing tests** `DeliveryActivitiesIT`: `scheduleTwiceSchedulesOnce`, `failCustomerIsNonRetryableDeliveryFailed`, `cancelBeforeScheduleBlocksLateSchedule`, `delayLeverSlowsSchedule` (`delayMs=300` → call ≥ 300 ms); architecture test.
- [ ] **Step 2 (Dmitry):** `-pl delivery -am verify` FAIL → implement → PASS. Commit `feat(17): Delivery as a Temporal worker`.

### Task 4: Ordering — orders, API and the saga workflow (v1 without the human step)

**Files:**
- Create: `ordering/` module: `OrderingApplication`; `domain/Catalog` (prices), `domain/OrderLine`; `application/Orders` (port), `application/OrderService` (place, find, history); `adapter/out/persistence/JdbcOrders` + `V1__ordering.sql` (`purchase_order(id, customer_id, status, amount, reason, idempotency_key unique null, created_at)`, `order_line`, `order_history(id bigserial, order_id, at, entry)`, `digest(id bigserial, at, waiting int)`); `adapter/in/web/OrdersController`; `adapter/out/temporal/TemporalOrderFlows` (start, signal, query via `WorkflowClient`); `adapter/in/temporal/OrderingActivitiesImpl`.
- Create: `ordering/.../workflow/` — `OrderWorkflow`, `OrderWorkflowImpl`, `OrderInput`, `OrderOutcome`, `OrderSnapshot`, `OrderingActivities`, and copies of `PaymentActivities`, `PaymentRequest`, `InventoryActivities`, `StockRequest`, `Line`, `DeliveryActivities`, `DeliveryRequest` (same names and prefixes as Tasks 1–3).
- Test: `ordering/src/test/.../workflow/OrderWorkflowTest.java`, `.../adapter/in/web/OrdersControllerIT.java`, `OrderingArchitectureTest.java`.

**Interfaces:**
- Consumes: activity contracts of Tasks 1–3.
- Produces:
  - `@WorkflowInterface interface OrderWorkflow { @WorkflowMethod OrderOutcome run(OrderInput input); @SignalMethod void confirmReceipt(); @SignalMethod void cancel(String reason); @QueryMethod OrderSnapshot live(); }` (signals and query implemented in Task 5; here `cancel` already works during the saga)
  - `record OrderInput(UUID orderId, String customerId, BigDecimal amount, List<Line> lines, Duration reminderAfter, Duration autoCloseAfter)`
  - `record OrderOutcome(String status, String reason)`; `record OrderSnapshot(String status, String step, Instant waitingUntil, int reminders)`
  - `@ActivityInterface(namePrefix = "Ordering") interface OrderingActivities { void record(UUID orderId, String status, String entry); void remind(UUID orderId, int number); int digest(Duration olderThan); }`
  - REST: `POST /api/orders {customerId, lines[{sku, quantity}]}` (header `Idempotency-Key` optional) → `202 {id, status: PENDING}`; `GET /api/orders/{id}` → `{id, customerId, status, amount, reason, history[{at, entry}]}`; unknown → `404`; bad SKU/quantity → `400`.
  - History entries: `payment reserved`, `payment declined: <reason>`, `stock reserved`, `stock unavailable: <reason>`, `delivery scheduled`, `delivery failed: <reason>`, `timeout at step delivery`, `cancelled: <reason>`, `stock released`, `payment refunded`, `delivery cancelled`.

- [ ] **Step 1: Failing workflow tests** in `OrderWorkflowTest` (`TestWorkflowEnvironment`, mocked activity implementations registered on their queues, `OrderingActivities` mock records calls):
  - `happyPathConfirms` — outcome after delivery: status `CONFIRMED` recorded, entries in order payment → stock → delivery (run continues to Task 5's wait; test cancels the workflow after asserting).
  - `paymentDeclinedRejectsWithoutCompensation` — `REJECTED`, reason `credit limit exceeded`, no refund/release/cancel calls.
  - `stockUnavailableRefunds` — refund called once; release called once (in-flight compensation of the failed step, harmless); `REJECTED`.
  - `deliveryFailedReleasesAndRefunds` — order of compensations: cancel delivery, release, refund.
  - `deliveryTimeoutCompensates` — delivery mock never completes; after 30 s (skipped time) `REJECTED`, reason `timeout at step delivery`, cancel/release/refund called.
  - `transientPaymentFailureIsRetried` — payment throws twice, then succeeds → `CONFIRMED`.
  - `compensationRetriedUntilItSucceeds` (Review Focus 4) — refund throws 3 times, then succeeds → `REJECTED`, refund called 4 times.
  - `cancelAtEachStepCompensatesStepsDoneAndInFlight` — parameterised over payment/inventory/delivery blocking on a latch: signal `cancel("customer")` → `CANCELLED`; compensations for every step started.
- [ ] **Step 2: Failing API tests** `OrdersControllerIT` (Testcontainers PostgreSQL, `TemporalOrderFlows` mocked): `placeReturns202AndStartsWorkflowOnce`; `unknownSkuIs400AndStartsNothing`; `quantityBelowOneIs400` (Review Focus 5); `getUnknownIs404`; `historyIsReturnedInOrder`.
- [ ] **Step 3: Failing `OrderingArchitectureTest`**: workflow package free of `org.springframework..`, `java.sql..`, `javax.sql..`, `java.time.Clock`, `java.util.Random`, `java.lang.Thread`, and of calls to `Instant.now()`/`LocalDateTime.now()`/`System.currentTimeMillis()`; hexagonal rules as Task 1.
- [ ] **Step 4:** Implement. Activity stubs: `Workflow.newActivityStub(PaymentActivities.class, ActivityOptions{taskQueue "payment", startToClose 10 s, retry: doNotRetry PaymentDeclined, StockUnavailable, DeliveryFailed})`, delivery adds `scheduleToClose 30 s`, compensation stubs without `scheduleToClose` and without `doNotRetry`. Compensations: a `Deque<Runnable>` pushed **before** each step is called (so the in-flight step is compensated), run in reverse inside `Workflow.newDetachedCancellationScope`. Cancel signal cancels the scope running the current step with `ActivityCancellationType.ABANDON`.
- [ ] **Step 5 (Dmitry):** `-pl ordering -am verify` → FAIL, then → PASS. Commit `feat(17): Ordering — the saga of 10 as a Temporal workflow`.

### Task 5: Human step — receipt signal, reminder, auto-close; query; cancel API

**Files:** Modify `OrderWorkflowImpl`, `OrdersController`, `TemporalOrderFlows`; test `OrderWorkflowTest`, `OrdersControllerIT`.

**Interfaces:**
- Produces: `POST /api/orders/{id}/receipt` → `202` when `CONFIRMED`, else `409`; `POST /api/orders/{id}/cancel {reason}` → `202` while `PENDING`, else `409`; `GET /api/orders/{id}/live` → `OrderSnapshot` (from the workflow query, also for closed workflows).

- [ ] **Step 1: Failing tests** (`TestWorkflowEnvironment`, durations `7d`/`14d` skipped):
  - `receiptInTimeEndsReceived` — signal at day 3 → `RECEIVED`, no reminder.
  - `noReceiptRemindsAtSevenDays` — at day 7 `remind(orderId, 1)` once, status still `CONFIRMED`; signal at day 9 → `RECEIVED`.
  - `noReceiptClosesAtFourteenDays` — `CLOSED`, one reminder.
  - `earlyReceiptSignalIsIgnored` (Review Focus 1) — signal while payment is running → saga continues; after `CONFIRMED` the workflow still waits and reminds at day 7.
  - `liveShowsStepAndWaitingUntil` — during delivery `step == "delivery"`; after `CONFIRMED` `waitingUntil == confirmedAt + 7d`.
  - `cancelAfterConfirmedIsIgnoredByWorkflow` — no compensation.
  - API: `receiptBeforeConfirmedIs409`, `cancelOnFinishedOrderIs409` (Review Focus 2: `REJECTED`, `CANCELLED`, `RECEIVED`, `CLOSED`), `cancelTwiceSecondIs409`, `liveOfUnknownIs404`.
- [ ] **Step 2:** Implement with `Workflow.await(duration, condition)`; status checks for the API come from `purchase_order.status`.
- [ ] **Step 3 (Dmitry):** `-pl ordering -am verify` FAIL → PASS. Commit `feat(17): the human step — receipt signal, reminder and auto-close on durable timers`.

### Task 6: Start robustness

**Files:** Modify `OrderService`, `TemporalOrderFlows`; create `adapter/in/schedule/StalePendingRescuer`; tests in `OrdersControllerIT`, new `StartRobustnessIT`.

**Interfaces:**
- Produces: workflow started with `WorkflowIdConflictPolicy.FAIL`/`WorkflowIdReusePolicy.REJECT_DUPLICATE`; `WorkflowExecutionAlreadyStarted` swallowed (already running = success); rescuer every `orders.rescue-interval` (30 s) starts workflows for `PENDING` orders older than 1 min without a running workflow.

- [ ] **Step 1: Failing tests:** `sameIdempotencyKeyInParallelIsOneOrder` (Review Focus 3: 10 parallel POSTs with one key → one row, one `start` call, all `202` with the same id); `differentKeysAreDifferentOrders`; `startFailureIsRescued` (start throws once → order `PENDING`; rescuer run → workflow started with id `order-<id>`); `rescuerStartingARunningWorkflowIsHarmless`.
- [ ] **Step 2 (Dmitry):** FAIL → implement → PASS. Commit `feat(17): idempotent order start and a rescuer for orders without a workflow`.

### Task 7: Against a real Temporal server — contract, schedule, digest

**Files:** Create `ordering/src/test/.../TemporalContainers.java` (Testcontainers `GenericContainer` of the pinned `temporalio/temporal` image, command `server start-dev --ip 0.0.0.0`, port 7233), `RealServerIT.java`; create `workflow/DigestWorkflow`, `DigestWorkflowImpl`, `adapter/in/temporal/DigestSchedule` (creates schedule `orders-digest`, daily, at startup, idempotent), `GET /admin/digests`, `POST /admin/digests/trigger`.

**Interfaces:**
- Produces: `@WorkflowInterface interface DigestWorkflow { @WorkflowMethod int run(Duration olderThan); }`; digest row `(at, waiting)`; `orders.digest.older-than` default `3d`.

- [ ] **Step 1: Failing tests** in `RealServerIT` (stub participant workers registered in the test on queues `payment`, `inventory`, `delivery` with the copied interfaces — this proves names and types match the participants' `namePrefix`es):
  - `orderRunsThroughRealServer` — `CONFIRMED` within 10 s, history entries as Task 4.
  - `receiptSignalOverRest` — `RECEIVED`.
  - `liveQueryOfClosedWorkflow` — `RECEIVED` returned after completion.
  - `scheduleCreatedOnceAcrossRestarts` — two context starts → one schedule `orders-digest`.
  - `triggeredDigestWritesARow` — trigger → `GET /admin/digests` has a new row.
- [ ] **Step 2 (Dmitry):** FAIL → implement → PASS. Commit `feat(17): real-server tests, daily digest on a Temporal schedule`.

### Task 8: Replay fixtures (v1) and the determinism guard

**Files:** Create `ordering/src/test/resources/histories/v1-*.json`, `ordering/src/test/.../workflow/ReplayTest.java`, `HistoryRecorder` (test helper).

- [ ] **Step 1:** Record three v1 histories from `TestWorkflowEnvironment` runs (`v1-confirmed-received.json`, `v1-reminded-received.json`, `v1-closed.json`) with `HistoryRecorder` (fetch the history of a finished run via the test env's `WorkflowClient` and write `WorkflowExecutionHistory.toJson(true)`); commit the files (they are fixtures, not regenerated per build).
- [ ] **Step 2:** `ReplayTest.v1HistoriesReplayAgainstCurrentCode` — `WorkflowReplayer.replayWorkflowExecution(history, OrderWorkflowImpl.class)` for each file → no exception.
- [ ] **Step 3 (Dmitry):** PASS (no implementation change). Commit `test(17): v1 histories replay against the current workflow code`.

### Task 9: Workflow v2 — second reminder through `getVersion`, three build variants

**Files:** Modify `OrderWorkflowImpl`; create `workflow/WorkflowVariant` (reads `workflow-variant.properties` from the classpath once: `v1`, `v2`, `unsafe`), `ordering/src/main/resources/workflow-variant.properties` (`variant=${wf.variant}`, resource filtering), `ordering/pom.xml` property `wf.variant` default `v2`; Jib tags: `jib` (v2), `jib-v1`, `jib-unsafe` via `-Dwf.variant=… -Djib.to.tags=…` in scripts.

**Interfaces:**
- Produces: v2: `Workflow.getVersion("second-reminder", DEFAULT_VERSION, 1)`; version 1 → second `remind(orderId, 2)` at `(reminderAfter + autoCloseAfter) / 2`; `DEFAULT_VERSION` → v1 path; variant `v1` never calls `getVersion` (behaves as before); variant `unsafe` adds the second reminder without `getVersion`.

- [ ] **Step 1: Failing tests:**
  - `v2RemindsTwice` — reminders at day 7 and 10.5, `CLOSED` at 14.
  - `ReplayTest.v1HistoriesReplayAgainstCurrentCode` still passes (v2 is compatible).
  - `ReplayTest.unsafeVariantFailsOnV1History` — replay of `v1-closed.json` with variant `unsafe` → `NonDeterministicException` (variant switched in-test through a package-private setter used only by tests).
- [ ] **Step 2 (Dmitry):** FAIL → implement → PASS. Commit `feat(17): workflow v2 behind getVersion; v1 and unsafe build variants for the upgrade drill`.

### Task 10: Compose and e2e

**Files:** Create `compose.yaml` (postgres with `postgres/init.sql` from 10; `temporal` = pinned CLI image, `server start-dev --ip 0.0.0.0 --db-filename /data/temporal.db --ui-port 8233`, volume `temporal-data`, healthcheck `temporal operator cluster health`; four services with `TEMPORAL_TARGET=temporal:7233`, ports per Global Constraints; Ordering env `ORDERS_RECEIPT_REMINDER_AFTER`, `ORDERS_RECEIPT_AUTO_CLOSE_AFTER`, image tag `${ORDERING_TAG:-jib}`); `scripts/e2e.sh`.

- [ ] **Step 1:** `e2e.sh` (fresh stack, `trap ERR` with line, `KEEP_STACK`, `SKIP_BUILD`; reminder 10 s, auto-close 20 s): scenarios 1–4 of 10 (happy → `CONFIRMED`; bob → `REJECTED` without compensation; TONGS-01 → refund → `REJECTED`; Delivery lever → cancel+release+refund → `REJECTED`); duplicate `Idempotency-Key` → one order; Delivery stopped → `REJECTED: timeout at step delivery` after ~30 s; cancel while Payment is slowed (`delayMs`) → `CANCELLED`; receipt → `RECEIVED`; no receipt → reminder entry at ~10 s and `CLOSED` at ~20 s; `live` equals `GET` status; `POST /admin/digests/trigger` → new digest row; prints `E2E OK`.
- [ ] **Step 2 (Dmitry):** `17-workflow-orchestration/scripts/e2e.sh` → `E2E OK`. Commit `feat(17): Compose with the Temporal dev server and e2e`.

### Task 11: Drills and reconciliation

**Files:** Create `scripts/drills.sh <1..6|all>` (structure of 16's: fresh stack per drill, `NOT STAGED` guard, results in `target/drills/results.md`, evidence on failure incl. `temporal workflow list` and DB dumps), `scripts/reconcile.sh <orders.txt>`, `scripts/test/reconcile-fixture.sh`.

**Interfaces:**
- Produces: `reconcile.sh` prints `orders=<n> final=<n> pending=<n> inconsistent=<n>`; exit 0 only if `pending=0` and `inconsistent=0`. Consistent: `CONFIRMED|RECEIVED|CLOSED` ⇒ payment `RESERVED`, every line reserved, delivery `SCHEDULED`; `REJECTED|CANCELLED` ⇒ no `RESERVED` payment, no reserved stock, no `SCHEDULED` delivery. Waits up to `RECONCILE_WAIT` (60 s) for pending orders.

- [ ] **Step 1:** Fixture cases first (canned query results), run → FAIL, implement `reconcile.sh` → PASS.
- [ ] **Step 2:** Drills (spec numbering): 1 `kill -9` Ordering during 20 s of orders → staged if ≥ 1 workflow open at the kill; 2 Payment stopped 10 s (orders finish `CONFIRMED`) and Delivery stopped 60 s (`REJECTED: timeout`); 3 restart the `temporal` container during orders → staged if workflows open at the restart; 4 receipt step on seconds: a third confirmed, a third reminded then confirmed, a third closed; 5 300 orders → p50/p95 of `created_at` → `CONFIRMED` entry; 6 upgrade: Ordering `jib-v1`, 10 orders waiting (reminder 40 s, close 80 s) → switch to `jib` (v2) → 10 new orders → old ones one reminder, new ones two; switch to `jib-unsafe` → an old workflow reports a non-determinism failure (`temporal workflow describe` shows a workflow task failure) → back to `jib` → old ones finish `CLOSED`.
- [ ] **Step 3 (Dmitry, one loop):** `e2e.sh && for n in 1 2 3 4 5 6; do drills.sh $n || echo "DRILL $n FAILED"; done` → six rows in `results.md`. Commit `feat(17): drills — crash, participant down, server restart, human step, load, live upgrade`.

### Task 12: Platform

**Files:** Create `k8s/` (kustomize: `app/databases.yaml` CNPG clusters `wf-db` with databases per service and `temporal-db` with `temporal` + `temporal_visibility`; `app/services.yaml` four Deployments + Services with `TEMPORAL_TARGET`; `app/route.yaml` HTTPRoutes `wf.localtest.me` → ordering, `temporal.localtest.me` → Temporal UI; `overlays/local`), `platform/apps/templates/workflow-orchestration.yaml` (two Applications: `temporal-17` from `https://go.temporal.io/helm-charts` chart `temporal` pinned 1.x, values for the CNPG database, server schema via the chart's schema jobs or a Job with `temporal-sql-tool` — Ruling which; and `workflow-orchestration` from `17-workflow-orchestration/k8s`), flag `workflowOrchestration: false` in `values.yaml`; `scripts/deploy-local.sh`, `scripts/live.sh` (order → `CONFIRMED` → receipt → `RECEIVED` through the gateway).

- [ ] **Step 1:** `kubectl kustomize 17-workflow-orchestration/k8s` renders `Cluster:2 Deployment:4 HTTPRoute:2`; `helm template` of the Temporal chart with our values renders without errors.
- [ ] **Step 2 (Dmitry):** `deploy-local.sh && live.sh` → `LIVE OK`. Commit `feat(17): on the platform — Temporal from its Helm chart on CNPG (flag workflowOrchestration off)`.

### Task 13: Docs, ADRs, CI

**Files:** Create `README.md`, `docs/start.md`, `docs/architecture.md` (Mermaid: services and queues; saga sequence; human step timeline), `docs/learning-notes.md` (drill table with numbers; 10 vs 17 comparison by 10's table rows; determinism rules; durable timers; signals vs queries vs updates; local activities; `io.temporal.workflow.Saga`; continue-as-new and child workflows; Temporal vs Camunda 8); `docs/adr/0020-orchestration-engine-temporal.md`, `0021-activities-in-participant-workers.md`, `0022-workflow-versioning-getversion-replay.md`; registry `docs/adr/README.md`; root `README.md` badge; `docs/textbook/questions.md` (expected Temporal questions); `.github/workflows/17-workflow-orchestration.yml` (`verify` with save cache, `checks` (exec bits, reconcile fixture, kustomize render), `e2e`, `drills`, `publish` matrix ordering/payment/inventory/delivery `fail-fast: false`; paths as 16 incl. `.github/actions/maven-cache/**`).

- [ ] **Step 1:** YAML parses; scripts 100755 in git; ADR registry lists 0020–0022. Commit `docs(17): README, start, architecture, learning notes, ADR-0020..0022, CI`.
