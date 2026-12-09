# B6 — Platform & manifests

Reviewer B6. Scope: `platform/` (App-of-Apps chart, profiles, components, kind config, Argo CD values), every
`k8s*/` directory, Kustomize overlays, Helm values (`17/k8s/temporal/values.yaml`, `platform/argocd/values.yaml`),
all `compose*.yaml`, all Dockerfiles, `20-progressive-delivery/skaffold.yaml`. Read only, nothing executed.

## Findings

### Critical

None found.

### Important

**I-1. Apicurio Registry is in-memory, but schemas are only registered by an Argo CD Sync hook. A registry pod
restart wipes the schemas and new consumers send every record straight to the DLT.** CROSS-CUTTING (15, 16)
- `15-cdc-debezium/k8s/app/registry.yaml:3` (Deployment, no persistence) + `:55-60` (Job `schema-init`, `hook: Sync`)
- `16-cqrs-event-sourcing/k8s/app/registry.yaml:3` + `:55-60` (same file apart from the comment)
- What is wrong: the Job runs only when Argo CD syncs the Application. Automated sync and selfHeal start a sync only
  when Git and the live objects differ. A restarted `apicurio` pod (OOM at its 512Mi limit, eviction, node drain,
  kind restart) is not a difference, so the registry comes back empty and stays empty until someone syncs by hand.
  The services use `apicurio.registry.auto-register: false` (`15-cdc-debezium/forge-service/src/main/resources/application.yaml:20`)
  and `ErrorHandlingDeserializer` with DLT parking (`.../KafkaErrorHandling.java:25-45`).
- Failure scenario: the apicurio pod restarts → later, forge-service restarts or a rollout starts a new pod with no
  schema cache → the schema lookup for each `cdc.forge.requests` record gets a 404 → the deserializer fails → the
  record goes to `cdc.forge.requests.DLT` at once. Work orders pile up on the DLT, Argo CD still shows Healthy/Synced,
  and no alert fires. Producers with an empty cache fail the same way (exact-version lookup).
- Fix: give Apicurio a persistent store (the SQL storage on a small CNPG cluster, or KafkaSQL on the platform Kafka).
  Or move the registration out of a hook: run it as a sidecar or init container of the apicurio pod, so every
  apicurio start registers again. At the least, document "after an apicurio restart, sync the app".

**I-2. `values-full.yaml` and 05's docs promise 8–10 GB for profile `full`. The profile now enables subprojects
06–21, whose own manifests request about 41.5 GiB of memory.**
- `platform/apps/values-full.yaml:1` ("Everything subprojects 06-12 need … (about 8-10 GB RAM)") against
  `:17-49` of the same file (13, 15–21, Istio, Prometheus, OpenBao, Kyverno … all `true`).
  `05-platform-gitops/docs/start.md:3` ("для `full` — 10+ ГБ памяти Docker").
- I summed the memory requests (replicas × container requests, CNPG instances, Keycloak, Kafka node pool,
  KafkaConnect) of the manifests that `full` deploys, without operators, Argo CD, istiod/ztunnel, Prometheus or the
  Temporal server. Result: about 42,500 MiB. The largest parts: 06 4.6 Gi, 07 4.0 Gi, 19 5.3 Gi, 20 5.3 Gi, 21 4.0 Gi,
  12 3.9 Gi.
- Failure scenario: a reader follows 05 (`platform/bootstrap.sh full`) with the 10–12 GB Docker VM that the doc asks
  for. kind nodes report the VM's memory, so pods schedule and then get OOM-killed or stay Pending. Argo CD waves
  never turn Healthy, and the root app retries until its limit runs out. The comment in `12/k8s/quota.yaml:1-3`
  already describes this mechanism.
- Fix: correct the comment and 05's start.md, or (better) keep `full` = "06–12" as the doc says and add an `all`
  profile for everything. State the real figure (roughly 45+ GB).

**I-3. 14's compose `schema-init` is not idempotent, so a second `up` of a kept stack fails.**
- `14-contracts-grpc/compose.yaml:41-52` runs `14-contracts-grpc/scripts/register-schemas.sh`. Lines `:23-35` of the
  script POST a new version whenever the artifact exists. They never check whether version 1.1.0 is already there.
  15 and 16 fixed exactly this (`15-cdc-debezium/k8s/app/schema-init/register-schemas.sh:25-29`, "a re-run (compose
  run starts schema-init again …)"). 14 kept the old copy.
- Failure scenario: `KEEP_STACK=true SKIP_BUILD=true 14-contracts-grpc/scripts/e2e.sh` (documented in
  `14/docs/start.md:43`), then run it again. `compose up -d --wait` starts the exited `schema-init` again. Apicurio
  still holds `forge.requests-value` 1.1.0, so the POST to `/versions` returns 409, the script exits 1, the
  `service_completed_successfully` dependency fails, and e2e stops with "compose up". (Needs one run to confirm that
  compose restarts the exited one-shot container. That is the behaviour I expect from compose v2, and the 15 comment
  describes it too.)
- Fix: port the idempotency check (`GET …/versions/$VERSION` = 200 → skip) to 14's script.

### Minor

**M-1. `ghcr.io/kafbat/kafka-ui:latest`.** CROSS-CUTTING: `09-events-kafka/compose.yaml:39`,
`10-outbox-saga/compose.yaml:38`, `11-observability/compose.yaml:39`. Every other image in the repo is pinned.
Scenario: a new kafka-ui release changes its env schema or UI, and a reader of the textbook gets a different
playground from the one described. A second machine silently runs another version. Fix: pin a version, so Renovate
can bump it.

**M-2. Skaffold's default profile cannot deploy after `deploy-local.sh`.** `20-progressive-delivery/skaffold.yaml:2-3,24-27`
advertises a default profile (local overlay, "the full canary with analysis"). That overlay includes Job
`inventory-migrate` with image `hephaestus/mesh-inventory`, which Skaffold retags. `scripts/deploy-local.sh:29-32`
leaves the completed Job in place. Scenario: `skaffold run` (no `-p dev`) → kubectl apply changes the immutable Job
pod template → "field is immutable" → the deploy fails. The dev overlay comment (`k8s/overlays/dev/kustomization.yaml:3-4`)
names this cause, but the default profile was not fixed. Fix: drop the Jobs in the default profile as well, or
document only `-p dev`. Nit: the same dev overlay comment says "no 2-minute pauses", but the Rollout pauses are 3m
(`k8s/app/inventory.yaml:112-125`).

**M-3. 15: the public route goes live one wave before the CDC slot exists.** `15-cdc-debezium/k8s/app/route.yaml:7`
puts the `cdc` HTTPRoute in wave 2. The `KafkaConnector` is in wave 3 (`connect.yaml:79`), and its own comment
(`connect.yaml:67-69`) says orders accepted before the slot exists are never published (`snapshot.mode: no_data`).
Scenario: first sync, Ordering Ready → an order is POSTed via http://cdc.localtest.me before Connect creates the slot
→ the outbox row is never captured → the order hangs. The window is short and only on first deploy, or after the slot
is dropped. Fix: move the route to wave 4 (or later than the connector).

**M-4. Ports bound to all interfaces where sibling subprojects deliberately bind to localhost.**
`08-resilience/compose.yaml:31-32` (supplier `/admin/faults`), `:39-40` (Toxiproxy API 8474, which can inject faults),
`:53-54`. Kafka EXTERNAL plaintext `9094:9094` in `09/compose.yaml:29-30`, `10/compose.yaml:28-29`, `11/compose.yaml:29-30`
(13–16 use `127.0.0.1:19094`). `22-quality-gates/compose.yaml:8-9` (SonarQube). 09–17 explain that the localhost
binding exists *because* the admin endpoints are open. Scenario: a laptop on café or corporate Wi-Fi exposes
unauthenticated fault injection and an open Kafka broker to the LAN. Fix: prefix with `127.0.0.1:`.

**M-5. A healthcheck that cannot fail.** `13-modular-monolith/compose.yaml:63-64`: supplier-stub `test: exit 0`.
`up --wait` reports it healthy at container start, and no service depends on it. Scenario: e2e's first supplier
calls race the stub's JVM start. The healthcheck suggests readiness that nobody checks. Fix: use an HTTP readiness
check (as in 07's `/dev/tcp` probe), or remove the healthcheck.

**M-6. No livenessProbe.** CROSS-CUTTING: every Deployment in `13/k8s/app/services.yaml`, `15/k8s/app/services.yaml`,
`16/k8s/app/services.yaml`, `17/k8s/app/services.yaml` and `18/k8s/app/services.yaml` has a startup and a readiness
probe only. 04–07/12/19–21 have a liveness probe, and 04 (`catalog.yaml:89`) explains why. Scenario: a deadlocked
listener thread or exhausted pool → readiness fails → the pod leaves the Service but is never restarted (one replica
each, so the service is down until someone deletes the pod). Fix: add the liveness probe on
`/actuator/health/liveness` as in 06.

**M-7. Profile comments and the platform README disagree with the profiles.** `platform/apps/values-scaling.yaml:1-3`
says "Only what 12, 13, 15 and 16 need", but `:26-29` also enables 17 (Temporal) and 18 (four catalog variants).
`platform/README.md:7,17` lists three profiles, while `bootstrap.sh:7,19` accepts six (`mesh`, `delivery`,
`supply-chain`), and the component list at `:18` misses openbao-seal and kyverno-audit. Scenario: a reader picks
`scaling` for the "lighter" 12 run and gets two extra subprojects on the laptop. Fix: update the comments and README.

**M-8. Connect image downloads the Debezium plugin without integrity checking.** `15-cdc-debezium/connect/Dockerfile:9-11`
uses `curl | tar` from Maven Central with no checksum or signature check. Scenario: a tampered or truncated download
produces a published image with an unverified plugin, which is notable in a repo whose 21 teaches supply-chain
checks. Fix: fetch `.sha1`/`.asc` and verify, or pin a SHA-256 build arg.

**M-9. Pods without a securityContext next to hardened ones.** `platform/components/redis/redis.yaml:33-53`,
`platform/components/observability/lgtm.yaml:30-56`, `15|16/k8s/app/registry.yaml` (apicurio),
`04/k8s/base/postgres.yaml`. No failure today, but under Pod Security "restricted" they would be rejected while
everything else passes. Fix: add `runAsNonRoot`/`seccompProfile`/`allowPrivilegeEscalation: false` where the images
allow it.

## Phase A candidates

| Candidate | Verdict | Why |
|---|---|---|
| `09-events-kafka/compose.yaml:39` kafka-ui `latest` | confirmed (M-1) | unpinned, the only `latest` among the images |
| `10-outbox-saga/compose.yaml:38` same | confirmed (M-1) | same |
| `11-observability/compose.yaml:39` same | confirmed (M-1) | same |
| `14-contracts-grpc/compose.yaml:49` wait loop without failure check | rejected | if Apicurio never comes up, `register-schemas.sh` (`set -eu`) gets HTTP 000 on POST and exits 1, so `schema-init` fails and the dependents do not start. The failure surfaces, though the message is misleading ("HTTP 000"). A real defect sits next to it: I-3 |
| `15-cdc-debezium/compose.yaml:49` same | rejected | same reasoning; 15's script is idempotent |
| `16-cqrs-event-sourcing/compose.yaml:49` same | rejected | same |
| `15-cdc-debezium/k8s/app/registry.yaml:73` same | rejected | Argo starts the wave-1 hook only after apicurio (wave 0, readinessProbe) is healthy. A failure still exits 1 → Job retries (OnFailure, backoffLimit 10) → sync fails visibly. The real problem is I-1 |
| `16-cqrs-event-sourcing/k8s/app/registry.yaml:73` same | rejected | same |
| `20-progressive-delivery/skaffold.yaml:16,34` image has no tag | rejected | Skaffold artifacts are untagged by design (Skaffold generates the tag). The real Skaffold defect is M-2 |
| docpaths in 17/18 start.md, docs/textbook | not my layer | B8 |

## Declined to judge (needs a real run)

- **17: two root-wave-1 Applications depend on each other.** `temporal-17` (chart; schema job = PreSync hook) needs
  `temporal-db` and Secret `temporal-db-app`, which the *other* wave-1 Application `workflow-orchestration` creates
  (`platform/apps/templates/workflow-orchestration.yaml:9-12,38-39`). Both apply at the same time. Whether the
  schema job just waits (missing secret → CreateContainerConfigError) and converges within the sync retries (10,
  ≤3m backoff), or exhausts them on a slow laptop, needs a cold `bootstrap.sh scaling`. A safer layout: `temporal-17`
  in wave 2, or `temporal-db` inside the Temporal Application.
- **07/21 NetworkPolicies allow kubelet probes via `ipBlock 172.16.0.0/12`** (`07-security/k8s/network-policies.yaml:311-312`
  etc., identical in 21). This depends on the Docker `kind` network being allocated from 172.16/12. On hosts with
  custom `default-address-pools` (for example 192.168/16), probes might be dropped, if kindnet's policy engine filters
  node-originated traffic at all. It also opens port 8080 to anything on that Docker network. Needs a run on such a
  host.
- **`platform/registry.sh:22-26`** relies on containerd's `config_path=/etc/containerd/certs.d`, which is on by
  default only in recent kind node images (comments elsewhere assume kind ≥0.30). Clusters made with older kind
  would silently ignore `hosts.toml`.
- Istio 1.30 against the Gateway API CRDs shipped by Envoy Gateway v1.8.3 (`istio.yaml:4`): version compatibility
  claimed in comments, not verifiable statically.
- Argo CD built-in health for CNPG `Cluster`, Strimzi `KafkaTopic`, ESO `PushSecret`: the wave ordering assumes
  these report real health. If one has no health check, its wave counts as healthy at once (for example PushSecrets
  in wave -1 before the ExternalSecrets in wave 0 in `21/k8s/secrets/seed.yaml`). ESO's 15s refresh would hide it,
  but this is unverified.
- Temporal chart 1.8.0 value keys (`server.config.namespaces.create`, `existingSecret/secretKey`) in
  `17/k8s/temporal/values.yaml`.

## Coverage

Read fully:
- `platform/` (README, kind, argocd values, apps chart + all 26 templates + 7 value files, all components,
  bootstrap/registry/down scripts as manifest context).
- `04-k8s-basics/k8s/**`, `06-service-communication/k8s/**`, `07-security/k8s/**` (kustomization, realm, netpol,
  secrets; workloads grepped for env/probes), `12-scaling-operations/k8s/**` and `k8s-jobs/` (quota arithmetic
  checked: requests ≈14.25 Gi, limits ≈21.75 Gi, matching the comment).
- 13/15/16/17/18 `k8s/**` (kustomizations, overlays, databases, routes, topics, registry, connect, temporal values;
  services.yaml by grep for images/env/probes/resources).
- 19 and 20 `k8s/**` (mesh, overlays, observability, authz; app workloads by grep).
- 21 `k8s/**` (all secrets, tls, policy, keycloak; app by grep + netpol diff against 07).
- Every `compose.yaml` (02, 03, 06–11, 13–19, 22; 15/16 by diff against 14).
- Dockerfiles: `03/catalog/Dockerfile`, `Dockerfile.jlink`, `15/connect/Dockerfile`.
- `20/skaffold.yaml`.

Sampled: service source and application.yaml only to confirm manifest behaviour (07 OAuth endpoints, 11 Modulith
outbox table, 15 DLT handling).
