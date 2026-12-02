# 19-service-mesh Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The 06 services under Istio Ambient in `hephaestus-19`: mTLS, L4/L7 authorization, v1/v2 traffic shifting, and resilience compared — Resilience4j in Ordering versus waypoint timeouts, retries and outlier detection — on the same Inventory faults, with drills and numbers.

**Architecture:** Three Maven modules copied from 06 (Jib images). Inventory gains a version header, a reservations counter and per-pod faults on the management port; Ordering gains a switchable Resilience4j decorator. Kubernetes manifests split into `k8s/app` (workloads) and `k8s/mesh` (ambient enrolment, waypoint, policies, two variants of one HTTPRoute, DestinationRule). Istio comes from a new platform component `istio` (Argo CD, Helm). Scripts deploy to kind, run e2e checks and drills; their parsers have fixture self-tests.

**Tech Stack:** Java 25, Spring Boot 4.1.2, Spring Cloud 2025.1.3, Resilience4j 2.3.0 core modules, Istio ambient (Helm: base, istiod, cni, ztunnel), Gateway API (CRDs from Envoy Gateway), k6 2.4.0, kind + Argo CD + CNPG, GitHub Actions.

**Spec:** `19-service-mesh/docs/superpowers/specs/2026-12-02-19-service-mesh-design.md`

## Global Constraints

- Packages `de.ibikus.appa.hephaestus.mesh.{gateway,ordering,inventory}`; artifacts `mesh-gateway`, `mesh-ordering`, `mesh-inventory`; parent `hephaestus-parent`; 06 and 08 are not modified.
- Images `hephaestus/mesh-<module>:jib` locally, `ghcr.io/cucumber405d/hephaestus/mesh-<module>` in CI (via `publish-image.yml`, as 06).
- Namespace `hephaestus-19`; ingress host `mesh.localtest.me` (Envoy Gateway → Spring Cloud Gateway); Compose gateway port 19080.
- Service accounts: `gateway`, `ordering`, `inventory`, `drill`; waypoint `waypoint` (GatewayClass `istio-waypoint`).
- Inventory: app port 8080 (in Services), management port 8081 (actuator + faults, never in a Service); Deployments `inventory-v1`, `inventory-v2` (label `version`), Services `inventory`, `inventory-v1`, `inventory-v2`; header `X-Inventory-Version: v1|v2`.
- Faults answer **503**; mesh and Resilience4j retry only 503, connect failures and per-attempt timeouts — never 4xx.
- Same numbers on both sides: 3 attempts in total, per-attempt timeout 1 s, overall 3 s; Ordering's own read timeout in mode `none` is 4 s (above the mesh's 3 s), in mode `r4j` 1 s per attempt.
- Mode property `ordering.inventory.resilience=none|r4j` (env `ORDERING_INVENTORY_RESILIENCE`, default `none`).
- Platform: component flag `istio`, app flag `serviceMesh`, both `false` in `values.yaml`, `true` in `values-full.yaml`; new profile `values-mesh.yaml` (gateway, cnpg, istio) for CI; Istio version pinned in `versions.istio` (latest 1.30.x at Task 5).
- English in code/scripts/YAML; docs in Russian; impact file per commit (CLAUDE.md).
- Dmitry runs every build and cluster command; commands to him as one loop with output to files under `target/`.

## Review Focus

1. Ordering gives up before the mesh finished retrying (app timeout ≤ mesh request timeout) → mode `none` read timeout 4 s, asserted by a test on the bound properties (Task 3) and a manifest check (Task 8).
2. A business 4xx (409 insufficient stock, 422 unknown SKU) retried by Resilience4j or the mesh → `r4jDoesNotRetryConflict` (Task 3), route `retry.codes: [503]` checked in the render job (Task 8).
3. Fault state left on a pod after a drill or a failed run → `drill.sh` resets faults on every Inventory pod before each scenario and in its `EXIT` trap; `faults.sh reset` is idempotent (Task 7).
4. Pods started before the namespace was enrolled are not captured → deploy order: namespace label first; e2e asserts every app pod is `HBONE` in `istioctl ztunnel-config workloads` (Task 6).
5. Weights that do not add up or a stale route variant → `route.sh <v1> <v2> [plain|resilient]` renders the one HTTPRoute from both inputs; e2e checks 100/0 and 0/100 exactly by header count (Task 6).

---

### Task 1: The 06 services in 19

**Files:** Create `19-service-mesh/pom.xml` (from 06's: Spring Cloud BOM 2025.1.3, Resilience4j BOM 2.3.0), `gateway/**`, `ordering/**`, `inventory/**` (copies of 06, packages renamed, artifacts `mesh-*`, Jib image names `hephaestus/mesh-*`), `compose.yaml` (06's, gateway on `${GATEWAY_PORT:-19080}`, project `hephaestus-19`), `scripts/compose-e2e.sh` (06's `e2e.sh`, renamed, port 19080).

- [ ] **Step 1:** Copy, rename; every 06 test (14 classes) unchanged except packages.
- [ ] **Step 2 (Dmitry):** `./mvnw -f 19-service-mesh/pom.xml verify` → PASS; `scripts/compose-e2e.sh` → `E2E OK`. Commit `feat(19): the 06 services as the subject of 19`.

### Task 2: Inventory — version, counter, faults

**Files:** Create `inventory/.../adapter/in/web/VersionHeaderFilter.java`, `adapter/in/web/FaultInjectionFilter.java`, `adapter/in/admin/FaultsEndpoint.java` (actuator `@WebEndpoint(id = "faults")`), `application/Faults.java` (thread-safe state); modify `application.yaml` (`management.server.port: ${MANAGEMENT_PORT:8081}`, expose `health,prometheus,faults`), `ReservationsController` (counter). Tests `FaultsTest`, `FaultInjectionIT`, `VersionHeaderTest`.

**Interfaces:**
- Produces (the spec's `/admin/faults` lives as an actuator endpoint on the management port — same port, same policy): `GET/POST/DELETE :8081/actuator/faults` — POST body `{"errorRate":0.3,"delayMs":0}` (`errorRate` 0..1, `delayMs` 0..30000, else 400), GET returns current state, DELETE resets; applies to `/api/**` on 8080 only (never to actuator); fault → `503` problem+json `type …/problems/injected-fault`; delay before handling.
- Produces: header `X-Inventory-Version` from env `INVENTORY_VERSION` (default `v1`) on every `/api/**` response; counter `inventory.reservations.received` (tag `version`) incremented on every `POST /api/reservations` before any fault decision — Prometheus name `inventory_reservations_received_total`.

- [ ] **Step 1:** Tests: `errorRate 1.0` → every `/api/stock/X` 503 with the problem type; `0.0` → 200; `0.3` over 1000 requests (seeded `RandomGenerator` injected into `Faults`) → 300 ± 45; `delayMs 200` → response ≥ 200 ms; invalid `errorRate 1.5` → 400; actuator health stays 200 under `errorRate 1.0`; header present with `v2` when env set; counter +1 per reservation attempt even when the fault answers 503.
- [ ] **Step 2 (Dmitry):** RED → implement → GREEN (`verify`). Commit `feat(19): inventory version header, reservation counter, per-pod faults`.

### Task 3: Ordering — Resilience4j mode

**Files:** Create `ordering/.../adapter/out/inventory/ResilientInventoryClient.java` (decorates the existing Inventory port adapter), `InventoryResilienceProperties.java` (`ordering.inventory.resilience`, retry/CB numbers); modify `InventoryClientConfiguration` (wire decorator when `r4j`), `InventoryClientProperties` (read timeout default 4 s), `application.yaml`; counter `ordering.inventory.calls` (tag `outcome`: `ok|business|unavailable`). Tests `ResilientInventoryClientTest` (uses 06's `StubInventoryServer`), `InventoryClientPropertiesTest`.

**Interfaces:** Consumes Task 1's port and `InventoryUnavailableException`. Produces env `ORDERING_INVENTORY_RESILIENCE=none|r4j`, `INVENTORY_READ_TIMEOUT`.
Resilience4j numbers: Retry `maxAttempts 3`, wait 100 ms exponential ×2 with jitter 0.5, retry on 503 / IO / timeout only; CircuitBreaker count window 20, min calls 10, failure rate 50 %, open 10 s, 3 half-open calls; per-attempt timeout = client read timeout 1 s in `r4j` mode. Open circuit or exhausted retries → `InventoryUnavailableException` (same 503 + Retry-After as 06).

- [ ] **Step 1:** Tests: `r4jRetriesUntilSuccess` (503, 503, 200 → success, stub saw 3); `r4jGivesUpAfterThreeAttempts` (always 503 → unavailable, stub saw 3); `r4jDoesNotRetryConflict` (409 → business error, stub saw 1); `r4jOpensCircuit` (20 failures → next call fails without hitting the stub); `r4jTimesOutPerAttempt` (stub delay 2 s → 3 attempts, total < 4 s); `noneModeDoesNotRetry` (503 → stub saw 1); `noneModeReadTimeoutIsAboveMeshTimeout` (bound default > 3 s).
- [ ] **Step 2 (Dmitry):** RED → implement → GREEN. Commit `feat(19): ordering calls inventory with or without Resilience4j`.

### Task 4: Kubernetes workloads

**Files:** Create `k8s/app/{kustomization.yaml,namespace.yaml,serviceaccounts.yaml,databases.yaml,gateway.yaml,ordering.yaml,inventory.yaml,ingress-route.yaml}`, `k8s/overlays/local/kustomization.yaml` (images `hephaestus/mesh-*:jib`, `imagePullPolicy: Never`), `k8s/kustomization.yaml` (→ `app` + `mesh`, images `…:pending`).

**Interfaces:** Produces the names in Global Constraints; Deployments from 06's (probes, resources, security context) plus `serviceAccountName`; `inventory-v1` 2 replicas (scenario 2 needs two pods behind one version), `inventory-v2` 1 replica; ordering 2, gateway 2; CNPG clusters `ordering-db`, `inventory-db` as in 06; `MANAGEMENT_PORT=8081` probes on 8081.

- [ ] **Step 1:** `kubectl kustomize 19-service-mesh/k8s/overlays/local` renders; counts checked by a script snippet reused in CI (Task 8): Deployment 4, Service 5, ServiceAccount 4, Cluster 2, HTTPRoute (ingress) 1. Commit `feat(19): workloads for kind`.

### Task 5: Mesh manifests and the platform component

**Files:** Create `k8s/mesh/{kustomization.yaml,enrol.yaml,waypoint.yaml,peer-authentication.yaml,authz-l4.yaml,authz-l7.yaml,outlier.yaml}`, `k8s/mesh/route/route.tmpl.yaml`, `scripts/route.sh`; platform: `platform/apps/templates/istio.yaml` (Applications `istio-base`, `istiod` with `profile: ambient`, `istio-cni` with `profile: ambient`, `ztunnel`; sync waves before apps), `platform/apps/templates/service-mesh.yaml` (Application `service-mesh`, path `19-service-mesh/k8s`), `platform/apps/values.yaml` (`versions.istio`, flags), `values-full.yaml`, new `values-mesh.yaml`.

**Interfaces:**
- `enrol.yaml`: namespace labels `istio.io/dataplane-mode: ambient`, `istio.io/use-waypoint: waypoint` (namespace object owned here, not in `k8s/app`; Task 4's `namespace.yaml` moves here if both render it).
- PeerAuthentication: namespace `STRICT`; selector PERMISSIVE for `app.kubernetes.io/name: gateway` and `cnpg.io/cluster` pods.
- L4 (`selector` Inventory pods, ztunnel): port 8080 from principal `cluster.local/ns/hephaestus-19/sa/waypoint`; port 8081 from `…/sa/drill`.
- L7 (`targetRefs` Service `inventory`, waypoint): `GET /api/stock/*` from `ordering`, `gateway`; `POST /api/reservations` from `ordering`.
- `route.sh <w1> <w2> plain|resilient` → `kubectl apply` of one HTTPRoute `inventory` (`parentRefs` Service `inventory`, backendRefs `inventory-v1`/`inventory-v2` with the weights; `resilient` adds `timeouts.request: 3s`, `timeouts.backendRequest: 1s`, `retry: {attempts: 2, codes: [503]}` — 3 attempts in total). `--dry-run` prints the YAML (used by tests).
- `outlier.yaml`: DestinationRule for `inventory.hephaestus-19.svc.cluster.local`: `consecutive5xxErrors: 3`, `interval: 5s`, `baseEjectionTime: 30s`, `maxEjectionPercent: 50`; applied/removed by drills, not in kustomization.

- [ ] **Step 1:** `scripts/test/route-fixture.sh`: `route.sh 90 10 plain --dry-run` equals `test/route/plain-90-10.yaml`; `resilient` variant equals its fixture; `route.sh 90 20` → exit 2 "weights must add up to 100".
- [ ] **Step 2:** Platform renders: `helm template platform/apps -f platform/apps/values-mesh.yaml` contains the four Istio Applications; `values.yaml` none. Commit `feat(19): ambient enrolment, policies, routes; istio platform component`.

### Task 6: Deploy and e2e on kind — the gate for retries

**Files:** Create `scripts/lib.sh` (`k`, `code`, `in_pod <sa> <cmd>` via a throwaway curl pod with that service account, `pods <selector>`), `scripts/deploy-local.sh` (jib build → kind load → `k8s/mesh/enrol.yaml` first → overlay → wait CNPG, rollouts → `route.sh 100 0 plain`), `scripts/e2e.sh`.

**Interfaces:** e2e checks, each printing `ok`/`FAIL`:
1. API smoke through `mesh.localtest.me` (06's flow: availability, order 201, insufficient 409, internal API hidden).
2. Every app pod `HBONE` in `istioctl ztunnel-config workloads`.
3. From a pod in a non-mesh namespace: `inventory.hephaestus-19:80` refused (STRICT).
4. As SA `gateway`: `GET /api/stock/ANVIL-01` 200, `POST /api/reservations` 403; as SA `drill` on `inventory:80` → 403; as `drill` on pod:8081 `GET /actuator/faults` 200; as `ordering` on pod:8081 → connection reset; as `ordering` direct to pod:8080 → reset (waypoint bypass).
5. `route.sh 100 0` → 200 requests all `v1`; `0 100` → all `v2`; back to `100 0`.
6. **Retry gate:** `route.sh 100 0 resilient`, faults `errorRate 0.5` on all v1 pods, 100 orders → client errors < 5 % and `inventory_reservations_received_total` grows by > 100. If the route is rejected (`kubectl explain httproute.spec.rules.retry` absent) or retries are not applied → **stop, ledger, ask Dmitry** (spec: VirtualService for the whole Inventory route or no mesh retries).

- [ ] **Step 1 (Dmitry):** platform `bootstrap.sh full` (or `mesh`) + `deploy-local.sh` + `e2e.sh` → `E2E OK`. Fix and repeat until green. Commit `feat(19): deploy to kind and mesh e2e`.

### Task 7: Drills

**Files:** Create `scripts/faults.sh` (`set <pod> <rate> <delayMs>`, `all <rate> <delayMs>`, `reset` — via SA `drill`), `scripts/load.js` (k6: `POST /api/orders` through Service `gateway` inside the cluster, fresh `orderId` per iteration, constant 20 rps; summary JSON on stdout when `SUMMARY_STDOUT`), `scripts/drill.sh <1..5|all>`, `scripts/drill_report.py`, `scripts/test/drill-fixture.sh` + `test/drill-fixture/`.

**Interfaces:** each run: reset faults → set mode (`ORDERING_INVENTORY_RESILIENCE` + rollout; `route.sh 100 0 plain|resilient`; outlier apply/delete) → 60 s load → collect: client error %, p99, orders ok, Inventory received (counter delta summed over pods), waypoint `upstream_rq_retry` and outlier ejections (`istioctl` / `/stats/prometheus` of the waypoint pod) → one CSV row `scenario,app,mesh,errors_pct,p99_ms,orders,inventory_received,mesh_retries,ejections,status` → `target/drills/<time>/results.md` via `drill_report.py`.
Scenarios: 1 — `all 0.3 0`, modes none/plain, r4j/plain, none/resilient, r4j/resilient; 2 — one v1 pod `1.0 0`, modes r4j/plain vs none/resilient+outlier (route 100/0, so both v1 pods take traffic); 3 — one v1 pod `0 3000`, modes none/plain, r4j/plain, none/resilient; 4 — weights 90/10 → 50/50 → 0/100 every 20 s under load, column distribution by header; 5 — e2e checks 3–4 rerun as a table.

- [ ] **Step 1:** Fixture: raw CSV + k6 summaries → expected `results.md` (including a `failed` row and a mode with zero mesh retries shown as `0`, not blank). RED → implement parser → GREEN (`bash scripts/test/drill-fixture.sh`).
- [ ] **Step 2 (Dmitry):** `drill.sh all` on kind → `results.md`. Commit `feat(19): drills — mesh vs Resilience4j, weights, access`.

### Task 8: CI

**Files:** Create `.github/workflows/19-service-mesh.yml` (paths: `19-service-mesh/**`, `platform/**`, maven files, the workflow).

- [ ] **Step 1:** Jobs: `verify` (maven-cache, `verify`); `checks` (exec bits, `route-fixture.sh`, `drill-fixture.sh`, kustomize counts from Task 4, mesh render: one `HTTPRoute` with `codes: [503]` from `route.sh … resilient --dry-run`, ordering env has no `INVENTORY_READ_TIMEOUT` below 4s in `none` mode, `helm template` of `values-mesh.yaml` with the Istio Applications); `e2e` (kind via `helm/kind-action` with `platform/kind/cluster.yaml`, inotify, hosts `mesh.localtest.me`, `bootstrap.sh mesh $REVISION`, wait Applications, `deploy-local.sh`, `e2e.sh`, upload `target/`); `publish` on main (`publish-image.yml`, matrix gateway/ordering/inventory, `hephaestus/mesh-<module>`).
- [ ] **Step 2 (Dmitry):** push branch → CI green. Commit `ci(19): verify, checks, e2e on kind with ambient, publish`.

### Task 9: Numbers, docs, ADRs (checkpoint before merge)

**Files:** `19-service-mesh/README.md`, `docs/{start,architecture,learning-notes}.md`, `docs/adr/0025-service-mesh-istio-ambient.md`, `docs/adr/0026-resilience-mesh-or-code.md`, ADR registry, root README badge 19, `docs/textbook/questions.md` (section «Service mesh»: ambient vs sidecar, HBONE/SPIFFE, ztunnel vs waypoint, why L4 behind a waypoint sees the waypoint, PERMISSIVE at the mesh edge, Gateway API vs Istio API boundary, retry storm, outlier detection vs circuit breaker, Linkerd/Cilium, Kiali).

- [ ] **Step 1:** Write from `results.md` of Dmitry's run only (n=1 noted); architecture with the request path (Envoy Gateway → Gateway pod → ztunnel → waypoint → ztunnel → Inventory). Commit `docs(19): results, architecture, ADR-0025/0026`.
