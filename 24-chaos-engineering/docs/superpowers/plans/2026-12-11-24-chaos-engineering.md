# 24-chaos-engineering Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The 08 services on kind, broken by Chaos Mesh experiments from git, each with a hypothesis checked ok/FAIL.

**Architecture:** Copy of 08 (Inventory, Supplier, Redis, Postgres) without Toxiproxy; Chaos Mesh as platform component
`chaosMesh`, app as `chaosEngineering`, profile `chaos`. Experiments are files in `chaos/`, applied, checked and removed
by `chaos.sh`; `drills.sh` runs all into `results.md`; CI runs E1 and E2.

**Tech Stack:** Java 25, Spring Boot 4 (as 08), Chaos Mesh v2.8.8 (Helm), kind + Argo CD, bash, python3, k6 not needed.

**Spec:** `24-chaos-engineering/docs/superpowers/specs/2026-12-11-24-chaos-engineering-design.md`

## Global Constraints

- Packages `de.ibikus.appa.hephaestus.chaos.*`; artifacts `chaos-inventory`, `chaos-supplier`; parent artifactId `chaos-engineering`.
- Images `hephaestus/chaos-*:jib` (local), `ghcr.io/cucumber405d/hephaestus/chaos-engineering-*` (CI publish).
- Namespace `hephaestus-24`, host `chaos.localtest.me`, Compose project `hephaestus-24`, port `24080`.
- Chaos Mesh v2.8.8, namespace `chaos-mesh`, `chaosDaemon.runtime: containerd`,
  `chaosDaemon.socketPath: /run/containerd/containerd.sock`, `dnsServer.create: true`, dashboard `securityMode: false`, no ingress.
- Every experiment: `selector.namespaces: [hephaestus-24]`, a label selector, explicit `duration`, `mode: all` (or `one` for pod-kill).
- Experiments are applied by scripts, never by Argo CD.
- Impact file per commit; code/YAML/scripts in English; docs in Russian; builds on JDK 25.

## Review Focus

1. An experiment left in the cluster after FAIL or Ctrl+C — `chaos.sh` removes it in a trap; Task 4 test runs an experiment whose check fails on purpose and asserts no chaos resource remains.
2. An experiment whose selector reaches outside `hephaestus-24` — `scripts/test/experiments-check.sh` rejects it (fixture with a bad file), Task 4.
3. The cache is empty when a fault starts, so "answers from cache" cannot hold — every experiment warms all three mechanisms first (Task 4 helper `warm`).
4. Chaos Mesh or its CRDs missing — `chaos.sh` fails at once with "Chaos Mesh is not installed (profile chaos)" (Task 4).
5. A fault kind the kernel cannot do — `capability.sh` (Task 1) marks it `unsupported`; `chaos.sh` refuses it with that word instead of a confusing FAIL (Task 4 reads `chaos/capability.txt`).

---

### Task 1: Chaos Mesh on the platform and a capability probe

**Files:** `platform/apps/templates/chaos-mesh.yaml` (Application, Helm chart `chaos-mesh` from
`https://charts.chaos-mesh.org`, version `2.8.8`, values from Global Constraints, wave like other operators);
`platform/apps/values.yaml` (`chaosMesh: false`, `chaosEngineering: false`, `chaosEngineeringPath: 24-chaos-engineering/k8s`);
`values-full.yaml` (both true); new `values-chaos.yaml` (minimal + both, path `24-chaos-engineering/k8s/overlays/local`);
`platform/bootstrap.sh` (profile list); `24-chaos-engineering/scripts/capability.sh`; `24-chaos-engineering/chaos/capability/`
(one minimal experiment per kind against a throwaway `probe-target` Deployment `nginx:1.29-alpine` + curl pod in
`hephaestus-24`); `24-chaos-engineering/chaos/capability.txt` (result).

**Interfaces:** Produces `chaos/capability.txt` lines `<Kind> supported|unsupported <note>` for NetworkChaos, PodChaos,
HTTPChaos, StressChaos, DNSChaos, TimeChaos, Workflow.

- [ ] **Step 1:** `helm template platform platform/apps -f platform/apps/values-chaos.yaml` contains Application `chaos-mesh` with
  the runtime/socket values; default values do not.
- [ ] **Step 2 (Dmitry):** `platform/bootstrap.sh chaos <branch>` (needs the branch pushed; the app path may not exist yet —
  its Application stays OutOfSync, fine), then `capability.sh` → each kind applied for 20 s against `probe-target`,
  observed effect (delay measured with curl, pod restarted, 503 seen, CPU in `kubectl top` or `/proc/loadavg`, DNS failure,
  `date` offset) → `capability.txt`. Expected: written file; no `supported` without an observed effect.
- [ ] **Step 3:** Commit `feat(24): Chaos Mesh on the platform, capability probe` (with the spec and this plan).

### Task 2: The 08 services as the subject of 24

**Files:** copy `08-resilience/{pom.xml,inventory,supplier,compose.yaml}` → `24-chaos-engineering/`; package dir
`resilience` → `chaos`; artifactIds/images per Global Constraints; Compose without `toxiproxy` (Inventory → `supplier:8080`
directly), project `hephaestus-24`, port `${INVENTORY_PORT:-24080}`; drop Toxiproxy from `SupplyResilienceIT` only if it
needs it (keep the IT, rule if changed); `README.md` stub; `scripts/compose-smoke.sh` (healthy: 3 mechanisms 200 `live`,
404 for `NOPE-01`).

- [ ] **Step 1 (Dmitry):** `./mvnw -f 24-chaos-engineering/pom.xml verify` → BUILD SUCCESS (same test counts as 08).
- [ ] **Step 2 (Dmitry):** `compose-smoke.sh` → `SMOKE OK`. Commit `feat(24): the 08 services as the subject of 24`.

### Task 3: Kubernetes manifests and the Application

**Files:** `k8s/app/{inventory,supplier,redis,kustomization}.yaml` (CNPG `Cluster inventory-db`, migrate Job hook, Deployments
with probes, `enableServiceLinks: false`, Services, HTTPRoute `chaos.localtest.me` to Inventory), `k8s/kustomization.yaml`
(GHCR, tag `sha-unpublished` until first publish), `k8s/overlays/local/kustomization.yaml` (`:jib`, `imagePullPolicy: Never`
for inventory/supplier and Jobs); `platform/apps/templates/chaos-engineering.yaml` (path `{{ .Values.chaosEngineeringPath }}`,
namespace `hephaestus-24`); `scripts/{lib.sh,deploy-local.sh}` (as 23: waits for the Application up to 10 min).

**Interfaces:** Produces labels `app.kubernetes.io/name: inventory|supplier|redis`; Services `inventory:80`, `supplier:80`,
`redis:6379`; Inventory env `SUPPLIER_URL=http://supplier`, `REDIS_URL=redis://redis:6379`.

- [ ] **Step 1:** Render: local overlay → Deployment 3, Service 3, Cluster 1, HTTPRoute 1; `values-chaos` Application path is
  the overlay.
- [ ] **Step 2 (Dmitry):** push, `deploy-local.sh` → `ok 24 deployed`. Commit `feat(24): manifests and the Application`.

### Task 4: The experiment runner, E1 and E2

**Files:** `scripts/chaos.sh <id>`, `scripts/lib.sh` additions, `chaos/e1-supplier-delay.yaml`, `chaos/e2-supplier-down.yaml`,
`scripts/test/experiments-check.sh` + `test/experiments/bad-{namespace,no-duration,no-selector}.yaml`.

**Interfaces:** `lib.sh`: `probe()` (curl pod `probe` in `hephaestus-24`), `ask <mechanism> <sku>` → sets
`STATUS SOURCE MILLIS` (as 08), `calls` → Supplier `/admin/stats` call count, `reset_calls`, `warm` (all three live once),
`apply_chaos <file>` / `remove_chaos <file>` (trap), `require_chaos_mesh`, `supported <Kind>` (reads `capability.txt`).
`chaos.sh` prints `ok …` lines and `<ID> OK` or `FAIL …`, and a `RESULT <id> <key>=<value> …` line for drills.

- [ ] **Step 1:** `experiments-check.sh` RED (script missing) → GREEN: real files pass, each bad file rejected.
- [ ] **Step 2:** E1 (NetworkChaos delay 1500 ms, `direction: to`, from inventory to supplier, 120 s): first request of
  `spring` ≥ 1000 ms (timeout seen), then 12 requests per mechanism; r4j and sccb: after ≤ 10 calls `source=cache` under
  200 ms; spring: 200 cache or 503 each ≥ 3000 ms. `RESULT E1 r4j_calls= sccb_calls= spring_calls= …`.
- [ ] **Step 3:** E2 (PodChaos pod-failure supplier, 60 s): the Supplier pod leaves the Service endpoints, so no call
  reaches it (counter not usable); the retry storm shows as time: 12 requests per mechanism, spring each ≥ 600 ms
  (3 attempts, backoff 200 + 400 ms) and answered from cache or 503; r4j and sccb after ≤ 10 requests answer from cache
  under 200 ms. `RESULT E2 spring_p50= r4j_fast_after= sccb_fast_after=`. After the 60 s, the next requests are `live`.
- [ ] **Step 4:** Review Focus 1: `CHAOS_FAIL_ON_PURPOSE=1 chaos.sh E1` exits 1 and `kubectl get networkchaos -n hephaestus-24`
  is empty afterwards. Review Focus 4: with the CRD absent (`kubectl get crd networkchaos.chaos-mesh.org` fails) the message.
- [ ] **Step 5 (Dmitry):** `chaos.sh E1`, `chaos.sh E2` → `E1 OK`, `E2 OK`. Commit `feat(24): experiment runner, E1 delay, E2 supplier down`.

### Task 5: E3 HTTP 503, E4 Redis killed, E6 DNS

**Files:** `chaos/e3-supplier-503.yaml` (HTTPChaos `replace code: 503`, target Response, port 8080, path `/api/offers/*`),
`chaos/e4-redis-kill.yaml` (PodChaos pod-kill, `mode: one`), `chaos/e6-supplier-dns.yaml` (DNSChaos `error`,
patterns `supplier*`, on inventory).

- [ ] **Step 1:** E3: 404 for `NOPE-01` stays 404 without retries (calls +1 per request); ANVIL-01 503 → breakers open,
  cache answers. E4: during the kill all three answer `live` 200; after Redis is Ready, a request then a second with
  Supplier delayed (reuse E1 file for 15 s) gives `cache` → cache refilled. E6: failure arrives < 500 ms (no connect wait),
  breakers open, cache answers.
- [ ] **Step 2 (Dmitry):** `chaos.sh E3|E4|E6` → OK each (or `unsupported` per capability). Commit `feat(24): E3 503, E4 Redis killed, E6 DNS`.

### Task 6: E5 CPU, E7 time, W workflow

**Files:** `chaos/e5-inventory-cpu.yaml` (StressChaos 2 workers 100 % on inventory, 60 s), `chaos/e7-inventory-time.yaml`
(TimeChaos `timeOffset: -1h`, `clockIds: [CLOCK_REALTIME]`), `chaos/w-scenario.yaml` (Workflow Serial: E1 30 s → E4 →
E2 30 s, StatusCheck HTTP `http://inventory.hephaestus-24/actuator/health/readiness`, `failureThreshold: 3`,
`abortWithStatusCheck: true`), `chaos/w-abort.yaml` (same with a StatusCheck on a path that returns 404 → must abort).

- [ ] **Step 1:** E5: measure p50/p99 of 60 requests per mechanism with and without stress → `RESULT` only, ok if all answers
  are 200 (no threshold). E7: breaker still opens after the window with Supplier delayed (E1 for 30 s) and still half-opens
  after ~10 s; `fetchedAt` of a cache answer is ~1 h behind the probe's `date -u` → ok.
- [ ] **Step 2:** W: Workflow `status` reaches `Succeed`; `w-abort` reaches `Abort` within 60 s.
- [ ] **Step 3 (Dmitry):** `chaos.sh E5|E7|W` → OK. Commit `feat(24): E5 CPU, E7 time, W workflow with status check`.

### Task 7: Drills and the report

**Files:** `scripts/drills.sh` (all ids from `chaos/` in order, `RESULT` lines → `raw.txt`), `scripts/drill_report.py`
(table per experiment: hypothesis held yes/no/unsupported, key numbers), `scripts/test/drill-fixture.sh`,
`test/drill-fixture/{raw.txt,expected.md}` (one unsupported, one failed, missing number shown as `—`).

- [ ] **Step 1:** Fixture RED → parser → GREEN.
- [ ] **Step 2 (Dmitry):** `drills.sh` → `target/drills/<time>/results.md`. Commit `feat(24): drills and report`.

### Task 8: CI

**Files:** `.github/workflows/24-chaos-engineering.yml` (as 23: verify, checks — exec bits, experiments check, fixtures,
render; compose smoke; e2e-kind — bootstrap `chaos`, wait incl. Application `chaos-engineering`, deploy, `chaos-ci.sh`
(E1, E2); publish on main, image-name `hephaestus/chaos-engineering-<module>`); `scripts/chaos-ci.sh`.

- [ ] **Step 1 (Dmitry):** PR → CI green. Commit `ci(24): verify, checks, smoke, chaos on kind, publish`.

### Task 9: Docs, ADR-0034, textbook

**Files:** README, `docs/{start,architecture,learning-notes}.md` (results.md numbers, n=1; Toxiproxy vs app faults (19) vs
Chaos Mesh table; variant C as continuous chaos; capability findings), `docs/adr/0034-chaos-mesh.md` + registry,
root badge and EN line, technology catalog row (Chaos Mesh ◆), `docs/textbook/questions.md` section «Chaos engineering»
(steady state, hypothesis, blast radius, abort conditions, game days, chaos in CI vs production, Chaos Mesh kinds and how
they work — tc/netem, iptables, ptrace/vDSO, DNS server; Chaos Mesh vs LitmusChaos vs Toxiproxy; why JVM timers ignore
CLOCK_REALTIME).

- [ ] **Step 1:** Commit `docs(24): results, architecture, ADR-0034`; PR; after merge the GHCR tag follow-up (as 23).
