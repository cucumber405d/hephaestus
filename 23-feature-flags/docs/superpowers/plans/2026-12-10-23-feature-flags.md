# 23-feature-flags Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The 06 services with OpenFeature flags in Ordering — a release toggle rolled out by share of customers, an ops kill switch and a targeted number — served by flagd in-process, flags as code from git, proven in Compose and on kind, with RPC vs in-process measured.

**Architecture:** Three Maven modules copied from 06 (Jib images), flags only in Ordering behind an application port `FeatureFlags` with an OpenFeature adapter (flagd provider, in-process; RPC selectable for the drill) and the OpenTelemetry traces hook. `flags/flags.json` is the single flag source: a named volume in Compose, a ConfigMap on kind that Argo CD creates but does not revert. A platform profile `flags` (minimal + app) runs it on kind.

**Tech Stack:** Java 25, Spring Boot 4.1.2, Spring Cloud 2025.1.3, OpenFeature Java SDK + flagd provider + OTel hook (java-sdk-contrib; latest at Task 3, Renovate-annotated), flagd image (latest at Task 4), Testcontainers, k6 2.4.0, kind + Argo CD + CNPG, GitHub Actions.

**Spec:** `23-feature-flags/docs/superpowers/specs/2026-12-10-23-feature-flags-design.md`

## Global Constraints

- Packages `de.ibikus.appa.hephaestus.flags.{gateway,ordering,inventory}`; artifacts `flags-gateway`, `flags-ordering`, `flags-inventory`; parent `hephaestus-parent`; 06 and 19 are not modified.
- Images `hephaestus/flags-<module>:jib` locally, `ghcr.io/cucumber405d/hephaestus/flags-<module>` in CI (`publish-image.yml`).
- Namespace `hephaestus-23`; host `flags.localtest.me`; Compose project `hephaestus-23`, gateway port `${GATEWAY_PORT:-23080}`.
- Flag keys and defaults (code defaults = safe): `order-stock-precheck` boolean, default `false`; `order-intake` boolean, default `true`; `max-order-lines` integer, default `20`, `wholesale` → `50`.
- Evaluation context: `targetingKey` = header `X-Customer-Id` (absent → `anonymous`), attribute `segment` = header `X-Customer-Segment` (absent → `retail`).
- Hard cap on lines (bean validation and `Order`): 50; the flag limit applies inside it (`400` above the flag's value).
- Kill switch answer: `503`, `Retry-After: 5`, problem type `…/problems/intake-paused`. Precheck shortage: `409`, problem `…/problems/insufficient-stock` with property `skus` (all short SKUs, sorted). Header `X-Stock-Precheck: on|off` on every `POST /api/orders` response.
- flagd ports: sync 8015 (in-process), evaluation 8013 (RPC); property `flags.provider=in-process|rpc` (env `FLAGS_PROVIDER`, default `in-process`), `flags.host` (env `FLAGS_HOST`, default `localhost`).
- Provider is set **non-blocking**: the service starts without flagd.
- English in code/scripts/YAML; docs in Russian; impact file per commit (CLAUDE.md).
- Dmitry runs every build and cluster command; commands to him as one loop with output to files under `target/`; long texts (commit, PR) as files.

## Review Focus

1. flagd unreachable at startup → service up, defaults apply (`orderIntake` open, precheck off, 20 lines) → `defaultsWhenProviderNotReady` (Task 3) and Compose e2e step «flagd stopped before Ordering» (Task 5).
2. Flag file with a type mismatch (e.g. `max-order-lines` variant `"fifty"`) → evaluation falls back to the code default, logged with reason `ERROR`, no 500 → `typeMismatchFallsBackToDefault` (Task 3).
3. Same customer, many requests during a rollout → always the same variant → `fractionalIsStickyPerCustomer` (Task 4).
4. Missing or empty `X-Customer-Id` → `anonymous`, one bucket for all anonymous calls; documented in learning-notes as the price of a missing key → `missingCustomerIsAnonymous` (Task 2).
5. Ops edit on kind reverted by Argo CD self-heal → `ignoreDifferences` on the flags ConfigMap; live step «Argo leaves the edit» after a forced refresh (Task 7).

---

### Task 1: The 06 services in 23

**Files:** Create `23-feature-flags/pom.xml` (from 06's: Spring Cloud BOM 2025.1.3), `gateway/**`, `ordering/**`, `inventory/**` (copies of 06, packages renamed, artifacts `flags-*`, Jib image names `hephaestus/flags-*`), `compose.yaml` (06's, project `hephaestus-23`, gateway `${GATEWAY_PORT:-23080}`), `scripts/compose-e2e.sh` (06's `e2e.sh`, port 23080), `README.md` stub; root `pom.xml` modules if 06 is listed there.

- [ ] **Step 1:** Copy, rename; every 06 test unchanged except packages.
- [ ] **Step 2 (Dmitry):** `verify` → PASS; `scripts/compose-e2e.sh` → `E2E OK`. Commit `feat(23): the 06 services as the subject of 23`.

### Task 2: Ordering — the flags port and the three behaviours

**Files:** Create `ordering/.../domain/Customer.java`, `domain/IntakePausedException.java`, `domain/StockShortageException.java`, `application/port/out/FeatureFlags.java`; modify `domain/Order.java` (`MAX_LINES` → 50, the hard cap), `application/port/in/PlaceOrderUseCase.java`, `application/service/OrderService.java`, `adapter/in/web/OrdersController.java` (headers → `Customer`, `X-Stock-Precheck`), `adapter/in/web/ProblemDetailsAdvice.java`. Test fakes `application/fakes/FakeFeatureFlags.java`; tests `OrderServiceFlagsTest`, `OrdersControllerFlagsTest`.

**Interfaces:**
- Produces `record Customer(String id, String segment)` with `static Customer of(@Nullable String id, @Nullable String segment)` (blank → `anonymous` / `retail`).
- Produces `interface FeatureFlags { boolean orderIntakeOpen(Customer c); boolean stockPrecheck(Customer c); int maxOrderLines(Customer c); }`.
- Produces `Order place(Customer customer, List<OrderLine> lines, Optional<String> idempotencyKey)` (replaces 06's two-argument form; the one-argument default goes).
- Order of checks in `place`: intake → lines limit (`InvalidValueException`, message `An order needs 1..<n> lines`) → precheck (`inventory.available(sku) < quantity` for each merged line; any short → `StockShortageException(List<String> skus)` sorted) → reserve. Precheck off → no `available` calls (06 behaviour).

- [ ] **Step 1:** Tests (service, `FakeFeatureFlags` + 06's `FakeInventory` extended with per-SKU availability): `intakeClosedRefusesBeforeAnything` (no reserve, no available calls); `precheckReportsEveryShortSku` (two of three short → `skus == [A, C]`, no reserve); `precheckOffKeepsTheOldPath` (no `available` calls, reserve called); `linesLimitFollowsTheFlag` (21 lines with flag 20 → 400 message `1..20`; same with flag 50 → ok); `missingCustomerIsAnonymous` (`Customer.of(null, " ")` → `anonymous`/`retail`).
- [ ] **Step 2:** Tests (web, `@WebMvcTest` as 06): `intakePausedIs503WithRetryAfter` (type `intake-paused`, `Retry-After: 5`); `shortageIs409WithAllSkus` (`$.skus` = list); `precheckHeaderOnEveryPost` (`on` / `off` on 201 and on 409); `headersBecomeTheCustomer` (fake records `Customer("c-7","wholesale")`); `fiftyOneLinesIs400` (bean validation cap).
- [ ] **Step 3 (Dmitry):** RED → implement → GREEN (`-pl ordering verify`). Commit `feat(23): ordering — intake switch, stock precheck, lines limit behind a flags port`.

### Task 3: The OpenFeature adapter

**Files:** Create `ordering/.../adapter/out/flags/OpenFeatureFlags.java`, `adapter/out/flags/FeatureFlagsConfiguration.java`, `adapter/out/flags/FlagsProperties.java` (`flags.provider`, `flags.host`, `flags.port` — default 8015 for `in-process`, 8013 for `rpc`, `flags.deadline` 500 ms); modify `ordering/pom.xml` (`dev.openfeature:sdk`, `dev.openfeature.contrib.providers:flagd`, `dev.openfeature.contrib.hooks:otel`, versions as properties with `# renovate:`-style comments as in the root POM), `application.yaml`. Test `OpenFeatureFlagsTest`.

**Interfaces:**
- Consumes Task 2's `FeatureFlags`, `Customer`.
- `OpenFeatureFlags(Client client)`; context per call: `new ImmutableContext(customer.id(), Map.of("segment", new Value(customer.segment())))` — explicit, no transaction-context propagator (virtual threads, hexagonal port).
- `FeatureFlagsConfiguration` registers the flagd provider with `OpenFeatureAPI.setProvider` (non-blocking), adds `TracesHook` globally and a logging hook at DEBUG, and shuts the API down on context close.

- [ ] **Step 1:** Tests with `InMemoryProvider`: each flag in both values; `wholesaleGetsFifty` (targeting via a variant map keyed per context is not supported by `InMemoryProvider` → test the context mapping with a recording provider/hook: `targetingKey == "c-7"`, attribute `segment == "wholesale"`); `defaultsWhenProviderNotReady` (provider that never becomes ready → `true`/`false`/`20`); `typeMismatchFallsBackToDefault` (`max-order-lines` returns a string → `20`, no exception); `hookSeesEvaluations` (a test hook registered like `TracesHook` receives `after` for each call).
- [ ] **Step 2 (Dmitry):** RED → implement → GREEN. Commit `feat(23): OpenFeature adapter — flagd provider, OTel traces hook, safe defaults`.

### Task 4: `flags.json` and flagd in tests

**Files:** Create `23-feature-flags/flags/flags.json` (three flags; `order-stock-precheck` with `fractional` on `targetingKey`, start at 10/90; `max-order-lines` with targeting `segment == "wholesale"` → 50; `metadata` with `owner` and `review-by` per flag), `flags/schema/flags.schema.json` (vendored flagd schema, version noted in a README line), `scripts/check-flags.py` (validates against the schema, prints `flags OK`), `scripts/test/check-flags-fixture.sh` (+ `test/flags/bad-type.json` → exit 1); ordering tests `FlagdInProcessIT` (Testcontainers `ghcr.io/open-feature/flagd`, `start --uri file:/flags/flags.json`, flags copied into a temp dir mounted read-write).

**Interfaces:** Consumes Task 3's configuration (point it at the container's mapped 8015/8013).

- [ ] **Step 1:** IT: `fractionalIsStickyPerCustomer` (100 evaluations of one key → one value); `fractionalShareMatches` (1000 keys `c-0..c-999` at 10 % → 100 ± 30 `true`); `fileChangeAppliesWithoutRestart` (rewrite `order-intake` default variant to off → `orderIntakeOpen` false within 10 s); `lastConfigSurvivesFlagdStop` (stop container → precheck value unchanged for 10 s); `rpcFallsBackToDefaultsWhenFlagdStops` (provider `rpc` → default after stop).
- [ ] **Step 2:** Fixture RED → `check-flags.py` → GREEN (`bash scripts/test/check-flags-fixture.sh`, `python3 scripts/check-flags.py flags/flags.json`).
- [ ] **Step 3 (Dmitry):** `verify` → PASS. Commit `feat(23): flags as code — flags.json, schema check, flagd ITs`.

### Task 5: Compose with flagd

**Files:** Modify `compose.yaml` (services `flags-init` — busybox copies `./flags/flags.json` into volume `flags`, then exits; `flagd` — image as Task 4, volume `flags` at `/flags`, `start --uri file:/flags/flags.json`, healthcheck; Ordering `FLAGS_HOST=flagd`, no `depends_on` flagd on purpose), `scripts/compose-e2e.sh`, create `scripts/flags.sh` (`set <flag> <variant>` — edits the volume copy through `docker compose exec flagd` or a one-shot container; `show`).

**Interfaces:** `flags.sh set order-intake off|on`, `set order-stock-precheck <percent>` (rewrites the fractional weights), `set max-order-lines-wholesale <n>`.

- [ ] **Step 1:** e2e additions, each `ok`/`FAIL`: precheck 100 % → order with two short SKUs → 409 `skus` both, header `on`; 0 % → 409 single SKU, header `off`; wholesale 50 lines 201, retail 21 lines 400; `order-intake off` → 503 within 10 s, reads 200, `on` → 201; flagd stopped, Ordering restarted → 201 with defaults (Review Focus 1); flagd started again → flags back.
- [ ] **Step 2 (Dmitry):** `scripts/compose-e2e.sh` → `E2E OK`. Commit `feat(23): compose with flagd, flags switched on the fly`.

### Task 6: Kubernetes manifests and the platform profile

**Files:** Create `k8s/{kustomization.yaml,gateway.yaml,ordering.yaml,inventory.yaml,flagd.yaml}` (from 06's; `flagd.yaml`: Deployment 1 replica, Service ports 8013/8015/8014 health, ConfigMap volume at `/flags`), `k8s/kustomization.yaml` `configMapGenerator` `feature-flags` from `../flags/flags.json` with `disableNameSuffixHash: true`, `k8s/overlays/local/kustomization.yaml` (images `:jib`, `Never`); platform: `platform/apps/templates/feature-flags.yaml` (Application `feature-flags`, path `23-feature-flags/k8s`, namespace `hephaestus-23`, `ignoreDifferences` on ConfigMap `feature-flags` `jsonPointers: [/data]`, `RespectIgnoreDifferences=true` via `platform.syncPolicyWith`), `values.yaml` (flag `featureFlags: false`), `values-full.yaml` (`true`), new `values-flags.yaml` (minimal + `featureFlags`).

- [ ] **Step 1:** Render checks (reused in CI): `kubectl kustomize 23-feature-flags/k8s/overlays/local` → Deployment 4, Service 4, ConfigMap `feature-flags` 1, Cluster 2; `helm template platform/apps -f platform/apps/values-flags.yaml` contains Application `feature-flags` with the `ignoreDifferences` entry; `values.yaml` does not.
- [ ] **Step 2:** Commit `feat(23): manifests, flagd on kind, platform profile flags`.

### Task 7: Deploy and live on kind

**Files:** Create `scripts/lib.sh`, `scripts/deploy-local.sh` (jib → kind load → overlay → wait CNPG and rollouts), `scripts/load.js` (k6: 100 customers `c-0..c-99`, `POST /api/orders` at 20 rps, counts `X-Stock-Precheck` per customer, summary JSON), `scripts/live.sh`; `scripts/flags.sh` gains a `--kube` mode (patches ConfigMap `feature-flags` in `hephaestus-23`).

- [ ] **Step 1:** live checks: rollout 10 → 50 → 100 % under load, 60 s each → share of customers `on` within ±5 p.p.; no customer seen both `on` and `off` within one step; kill switch `off` → time until the first 503 measured and printed (expected ≤ 120 s, spec), back `on`; `argocd app get feature-flags --hard-refresh` then ConfigMap still holds the edit (Review Focus 5).
- [ ] **Step 2 (Dmitry):** `bootstrap.sh flags <branch>` + `deploy-local.sh` + `live.sh` → `LIVE OK` with the printed numbers. Commit `feat(23): live rollout by flag on kind`.

### Task 8: Drill — RPC vs in-process

**Files:** Create `scripts/drill.sh` (Compose: for `FLAGS_PROVIDER` in `in-process rpc`: restart Ordering, 60 s k6 at 20 rps → p50/p99; stop flagd mid-run → errors and the variant served), `scripts/drill_report.py`, `scripts/test/drill-fixture.sh` + `test/drill-fixture/`.

- [ ] **Step 1:** Fixture: two k6 summaries + event log → expected `results.md` (a mode with zero errors shown as `0`). RED → parser → GREEN.
- [ ] **Step 2 (Dmitry):** `drill.sh` → `target/drills/<time>/results.md`. Commit `feat(23): drill — RPC vs in-process`.

### Task 9: CI

**Files:** Create `.github/workflows/23-feature-flags.yml` (paths as 19's plus `23-feature-flags/**`).

- [ ] **Step 1:** Jobs: `verify` (maven-cache `save: "true"`, `verify dependency:resolve-plugins`); `checks` (exec bits, `check-flags.py`, its fixture, drill fixture, render checks from Task 6); `e2e` (Compose, `compose-e2e.sh`); `e2e-kind` (kind, `bootstrap.sh flags $REVISION`, wait Applications, `deploy-local.sh`, `live.sh` with shorter steps via env); `publish` on main.
- [ ] **Step 2 (Dmitry):** push → CI green. Commit `ci(23): verify, checks, compose e2e, live on kind, publish`.

### Task 10: Numbers, docs, ADR (checkpoint before merge)

**Files:** `23-feature-flags/README.md`, `docs/{start,architecture,learning-notes}.md`, `docs/adr/0033-feature-flags-openfeature-flagd.md`, ADR registry, root README badge 23, `docs/textbook/questions.md` (section «Feature flags»: flag kinds and lifetimes, release toggle vs canary of 20, in-process vs RPC, sticky fractional rollout, safe defaults, GitOps vs ops flags, ConfigMap propagation delay, flag debt and removal, OpenFeature as a standard vs vendor SDKs, OTel semantic conventions for flags).

- [ ] **Step 1:** Write from Dmitry's `results.md` and `live.sh` output only (n=1 noted). Commit `docs(23): results, architecture, ADR-0033`.
