# 20-progressive-delivery Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 19's services in `hephaestus-20` under Istio Ambient with Argo Rollouts (Inventory canary on HTTPRoute weights with Prometheus analysis of waypoint metrics, Ordering blue-green with a Job check), SLO-as-code with burn-rate alerts through Alertmanager, Skaffold for the inner loop — proven by e2e and drills.

**Architecture:** No service code: manifests reuse 19's GHCR images. Platform gets `monitoring` (kube-prometheus-stack, trimmed) and `argoRollouts` (controller + Gateway API plugin), plus profile `delivery`. 20's kustomize: `app` (Rollouts, Services, CNPG), `mesh` (as 19, three Inventory Services), `observability` (PodMonitor on the waypoint, AnalysisTemplates, generated PrometheusRule, AlertmanagerConfig, webhook receiver). Scripts deploy, check, drill; parsers have fixtures.

**Tech Stack:** Argo Rollouts (chart 2.41.x, app 1.9.x) + rollouts-plugin-trafficrouter-gatewayapi (0.16.x), kube-prometheus-stack (87.x), Sloth (CLI, rules generated and committed), Skaffold v2, Istio 1.30.4 ambient, k6 2.4.0, kind + Argo CD.

**Spec:** `20-progressive-delivery/docs/superpowers/specs/2026-12-03-20-progressive-delivery-design.md`

## Global Constraints

- Namespace `hephaestus-20`; images `ghcr.io/cucumber405d/hephaestus/mesh-{gateway,ordering,inventory}:sha-fed4fcf` (19); local overlay `hephaestus/mesh-*:jib`, `imagePullPolicy: Never`. No changes to 19's code or manifests.
- Inventory: `Rollout inventory` (canary), Services `inventory` (parentRef of the route), `inventory-stable`, `inventory-canary`; one `HTTPRoute inventory` (backendRefs stable/canary) without `timeouts`/`retry`; steps setWeight 10 → 30 → 60 → 100 with analysis between them.
- Ordering: `Rollout ordering` (blue-green), Services `ordering` (active), `ordering-preview`; `prePromotionAnalysis` of type Job (read-only `GET /api/orders/availability/BULK-01` against the preview, any non-200 fails); `autoPromotionEnabled: true` after the analysis.
- Modes: Ordering `ORDERING_INVENTORY_RESILIENCE=none`; no mesh retries.
- Canary analysis success: 5xx share < 1 % and p99 < 500 ms over the last 2 minutes on `destination_service_name="inventory-canary"` with ≥ 50 requests in that window; fewer requests = failure (`inconclusive` is not success).
- SLO: Inventory availability (non-5xx share) 99.5 %, period 1 day (scaled for the stand); multi-window multi-burn-rate alerts from Sloth; Alertmanager → webhook receiver `alert-sink` in `hephaestus-20`.
- Platform flags: `monitoring`, `argoRollouts`, `progressiveDelivery` (false in values.yaml; `monitoring` + `argoRollouts` true in `full` and in new `delivery` profile: argocd, gateway, cnpg, istio, monitoring, argoRollouts); `progressive-delivery` Application gets `ignoreDifferences` on the HTTPRoute backendRef weights.
- English in code/scripts/YAML; docs Russian; impact file per commit; Dmitry runs everything that needs Maven, Docker, kind or the network.

## Review Focus

1. Analysis that passes on no data (canary got no traffic, metric name wrong) → AnalysisTemplate requires the request count; e2e bad release must abort (Task 4).
2. Argo CD selfHeal fighting the plugin's weights → ignoreDifferences rendered and checked in CI (Task 1, Task 7).
3. Faults left on canary pods after an aborted release (pods scaled down, but a retry of the drill finds faulted stable pods) → faults reset on every Inventory pod before and after each scenario (Task 5).
4. Generated PrometheusRule out of date with the SLO source → CI regenerates with Sloth and diffs (Task 3, Task 7).
5. Alert that cannot reach the receiver (AlertmanagerConfig not selected by the Alertmanager) → e2e asserts the receiver logged the alert, not that a rule exists (Task 4).

---

### Task 1: Platform — monitoring, Argo Rollouts, profile delivery

**Files:** `platform/apps/templates/monitoring.yaml` (Application kube-prometheus-stack: Prometheus + operator + Alertmanager; off: grafana, node-exporter, kube-state-metrics, default rules; `podMonitorSelectorNilUsesHelmValues: false`, `ruleSelectorNilUsesHelmValues: false`, `alertmanagerConfigSelector` matching label `hephaestus.io/alerts: "true"`; Prometheus 2 d retention, small resources), `templates/argo-rollouts.yaml` (chart argo-rollouts with initContainer copying the plugin image to `/plugins` and `trafficRouterPlugins` `argoproj-labs/gatewayAPI` → `file:///plugins/rollouts-plugin-trafficrouter-gatewayapi`), `templates/progressive-delivery.yaml` (Application, path `20-progressive-delivery/k8s`, ignoreDifferences `HTTPRoute` jqPathExpressions `.spec.rules[].backendRefs[].weight`), `values.yaml` (`versions.kubePrometheusStack`, `versions.argoRollouts`, `versions.rolloutsGatewayApiPlugin`; flags), `values-full.yaml`, new `values-delivery.yaml`, `bootstrap.sh` (profile list).

- [ ] **Step 1 (Dmitry):** `helm search repo` for the three versions (pin the latest stable), `helm template platform/apps -f values-delivery.yaml` → Applications monitoring, argo-rollouts (+ istio, gateway, cnpg); `-f values.yaml` → none of them. Commit `feat(20): monitoring and Argo Rollouts on the platform; profile delivery`.

### Task 2: 20's workloads and mesh

**Files:** `20-progressive-delivery/k8s/{kustomization.yaml,app/*,mesh/*}`, `k8s/overlays/local/kustomization.yaml`. `app`: serviceaccounts (gateway, ordering, inventory, drill), CNPG + migration Jobs (from 19), Gateway Deployment, `Rollout ordering` (blue-green), `Rollout inventory` (canary, 3 replicas, plugin `argoproj-labs/gatewayAPI` with `httpRoute: inventory`, `namespace: hephaestus-20`, steps with `analysis` → template `canary-sli`), Services listed in Global Constraints, ingress HTTPRoute `delivery.localtest.me`. `mesh`: enrol, waypoint (same as 19, including `proxyStatsMatcher`; the analysis uses Istio standard metrics `istio_requests_total` / `istio_request_duration_milliseconds_bucket`), PeerAuthentication (STRICT + PERMISSIVE edge as 19), AuthorizationPolicy L4/L7 targeting `inventory`, `inventory-stable`, `inventory-canary`, `ordering`, `ordering-preview` as needed, `HTTPRoute inventory` (stable 100, canary 0).

- [ ] **Step 1:** `kubectl kustomize` of `k8s` and the overlay; counts: Rollout 2, Deployment 1, Service 7, HTTPRoute 2, AuthorizationPolicy 2+, Cluster 2; images as Global Constraints. Commit `feat(20): Rollouts for Inventory (canary) and Ordering (blue-green) under the mesh`.

### Task 3: SLI, SLO, alerts

**Files:** `k8s/observability/{podmonitor-waypoint.yaml,analysis-canary-sli.yaml,analysis-preview-smoke.yaml,alertmanager-config.yaml,alert-sink.yaml}`, `slo/inventory.sloth.yaml` (Sloth spec: availability 99.5 %, `istio_requests_total{destination_service_name=~"inventory.*",response_code=~"5.."}` over total), `k8s/observability/prometheusrule-slo.yaml` (generated), `scripts/gen-slo.sh` (runs Sloth in Docker with the 1 d period windows file `slo/windows-1d.yaml`; `--check` compares with the committed file).

**Interfaces:** AnalysisTemplate `canary-sli` (args none; metrics `error-rate`, `p99`, `requests`; provider prometheus `http://kube-prometheus-stack-prometheus.monitoring:9090`); AnalysisTemplate `preview-smoke` (Job: curl image, 10 GETs to `http://ordering-preview/api/orders/availability/BULK-01`, exit 1 on any non-200); alert names `InventoryAvailabilityPageBurn` / `…TicketBurn` (Sloth defaults renamed via spec); receiver Service `alert-sink:80`.

- [ ] **Step 1:** `scripts/test/slo-fixture.sh`: `gen-slo.sh --check` fails on a tampered copy, passes on the committed rules; `promtool check rules` (in Docker) on the generated file. RED → write spec/windows → GREEN (Dmitry runs Docker). Commit `feat(20): SLI analysis, SLO as code, Alertmanager to a webhook sink`.

### Task 4: Deploy and e2e on kind

**Files:** `scripts/lib.sh` (as 19: `k`, `probe`, `as`, `faults_on/off`, `inventory_ips [canary|stable]` by `rollouts-pod-template-hash` of the Rollout's `status.currentPodHash`/`stableRS`), `scripts/deploy-local.sh` (namespace first, overlay, CNPG, jobs, Rollouts healthy, `kubectl argo rollouts` not required — use `kubectl get rollout -o jsonpath='{.status.phase}'`), `scripts/e2e.sh`.

e2e checks: API through `delivery.localtest.me`; good release (patch Inventory template env `INVENTORY_VERSION=v2`) → phase `Healthy`, all requests `v2`, route weights stable 100; bad release (`v3`, faults 0.3 on canary pods once Ready) → phase `Degraded`/aborted, route back to stable 100, `v2` serves; blue-green Ordering (template env change) → preview Job analysis passes, active switches; alert: faults 0.3 on all Inventory pods with k6 load → `alert-sink` logs `InventoryAvailabilityPageBurn` within 10 min; faults reset → alert resolved message.

- [ ] **Step 1 (Dmitry):** `bootstrap.sh delivery <rev>` (or full) + `deploy-local.sh` + `e2e.sh` → `E2E OK`. Commit `feat(20): deploy to kind and progressive delivery e2e`.

### Task 5: Drills

**Files:** `scripts/load.js` (k6 orders through Service `gateway`, constant rate; from 19), `scripts/drill.sh <1..4|all>`, `scripts/drill_report.py`, `scripts/test/drill-fixture.sh` + fixture.
Scenarios: 1 good release — time per step, total time, client errors; 2 bad release — time to abort, client errors during the canary vs the same faults on all pods for the same time (blast radius); 3 blue-green — preview check time, errors at switch; 4 budget burn — time to `firing` and to `resolved`, burn rate at firing. Results `target/drills/<time>/results.md`.

- [ ] **Step 1:** fixture RED → parser → GREEN; **Step 2 (Dmitry):** `drill.sh all`. Commit `feat(20): drills — canary, abort, blue-green, burn-rate alert`.

### Task 6: Skaffold

**Files:** `20-progressive-delivery/skaffold.yaml`: artifact `hephaestus/mesh-inventory` built with Jib from `../19-service-mesh` (module `inventory`), deploy `kubectl` + kustomize `k8s/overlays/local`, profile `dev` patching `Rollout inventory` to `strategy.canary.steps: []`; `scripts/inner-loop.sh` (runs `skaffold run -p dev`, then touches an Inventory source file in 19 and runs it again; prints seconds from start until a pod of the new revision answers `/actuator/health`; restores the file's mtime only — no content change).

- [ ] **Step 1 (Dmitry):** `skaffold diagnose`, `skaffold run -p dev`, `scripts/inner-loop.sh` → seconds. Commit `feat(20): Skaffold inner loop`.

### Task 7: CI

**Files:** `.github/workflows/20-progressive-delivery.yml` — `checks` (exec bits, fixtures, kustomize counts, platform render with `values-delivery.yaml` including the ignoreDifferences, `gen-slo.sh --check`, `promtool`), `e2e` (kind + `bootstrap.sh delivery`, wait Applications, `deploy-local.sh` with images built from 19 via Jib, `e2e.sh`; alert check may be skipped in CI with `E2E_ALERT=false` if the runner is too slow — ledger it). No publish.

- [ ] **Step 1 (Dmitry):** PR → green. Commit `ci(20): checks and e2e on kind`.

### Task 8: Numbers, docs, ADRs (checkpoint before merge)

**Files:** README, `docs/{start,architecture,learning-notes}.md`, `docs/adr/0027-progressive-delivery-argo-rollouts.md`, `docs/adr/0028-slo-as-code-burn-rate.md`, ADR registry, root README badge, textbook questions (Rollouts canary/blue-green, analysis, Gateway API plugin, SLI/SLO/error budget, burn rate, Alertmanager routing, Skaffold vs Tilt, Flagger/Kayenta).

- [ ] **Step 1:** write from Dmitry's results only (n=1). Commit `docs(20): results, architecture, ADR-0027/0028`.
