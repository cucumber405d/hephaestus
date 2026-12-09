# B8 — Documentation review

Scope: README.md, docs/start.md, docs/architecture.md, docs/learning-notes.md of every subproject, docs/adr/, root
README.md and docs/ (domain.md, technology-catalog.md, start.md, textbook/questions.md), plus platform/README.md and
the small READMEs under contracts/ and pacts/. docs/superpowers/ skipped as instructed.

Overall: the docs are unusually accurate. Every relative Markdown link resolves (automated check over all in-scope
`.md`). Every repo path written in backticks or code blocks exists, apart from the cases below and the
placeholders/globs. Sampled numbers and names (ports, timeouts, pool sizes, quotas, KEDA limits, canary steps,
analysis thresholds, image tags, class and test names, CLI arguments of the scripts) matched the code in almost
every case.

## Findings

### Critical

None.

### Important

**I-1. `01-modern-java/docs/start.md:18`: the documented "network tests" command runs zero tests.**
- What is wrong: the doc says `.\mvnw.cmd -f 01-modern-java/next/pom.xml test -Dgroups=network`.
  `01-modern-java/next/pom.xml:53` hard-codes `<excludedGroups>network</excludedGroups>` as a literal, not a
  property. With the JUnit Platform provider, `groups` becomes an include tag and `excludedGroups` an exclude tag,
  and exclusion wins. `learning-notes.md:288` repeats the same advice.
- Scenario: the reader runs the command to try the HTTP/3 probe (`Http3ProbeTest`, `@Tag("network")`). Surefire
  selects nothing, prints `Tests run: 0` and reports BUILD SUCCESS. The reader concludes the network test passed,
  but it never ran.
- Fix: in next/pom.xml use `<excludedGroups>${excludedGroups}</excludedGroups>` with the property
  `<excludedGroups>network</excludedGroups>`. Then document `-Dgroups=network -DexcludedGroups=` (or
  `-DexcludedGroups=none`).

**I-2. `01-modern-java/docs/start.md:14`: the formatting step only works on the author's machine.**
- What is wrong: it sets `$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-25.0.5.8-hotspot"`, a
  patch-level path. Line 7 of the same file already shows the robust `Get-ChildItem … -like "jdk-27*"` pattern.
- Scenario: a reader with any other Temurin 25 update (for example 25.0.6+7) runs the line. JAVA_HOME points to a
  directory that does not exist, `mvnw.cmd` fails with "JAVA_HOME is set to an invalid directory", and spotless
  never runs.
- Fix: use the same lookup as line 7 with `-like "jdk-25*"`.

**I-3. `15-cdc-debezium/contracts/released/README.md:3`: claims a proto-compatibility check that does not exist in
15. CROSS-CUTTING (copied from 14).**
- What is wrong: the README says "`scripts/check-proto.sh` (`buf breaking`) and `SchemaCompatibilityIT` compare the
  current sources with this baseline". `15-cdc-debezium/scripts/` has no `check-proto.sh`, and
  `.github/workflows/15-cdc-debezium.yml` has no buf step (grep for `buf|check-proto|breaking` finds only the Pact
  plugin step). Only the Avro half (`SchemaCompatibilityIT`) exists. `released/1.0.0/proto` is frozen but nothing
  compares against it.
- Scenario: a reader changes a field type in 15's `quote.proto`, a WIRE break. Relying on the README, they expect
  CI to fail. CI is green, because no buf check runs; only Pact may catch it, and only if the field is in the pact.
- Fix: either copy `14-contracts-grpc/scripts/check-proto.sh` into 15 and add the CI step, or reword the README to
  "Avro only (`SchemaCompatibilityIT`); the proto baseline is kept for reference, buf runs in 14".

**I-4. `16-cqrs-event-sourcing/contracts/released/README.md:3`: same defect as I-3. CROSS-CUTTING.**
- What is wrong: the same text. 16 has no `scripts/check-proto.sh` and no buf step in
  `.github/workflows/16-cqrs-event-sourcing.yml`.
- Scenario: the same as I-3. A breaking `quote.proto` change in 16 passes CI.
- Fix: the same as I-3.

**I-5. `15-cdc-debezium/pacts/README.md:5`: references a script that does not exist.**
- What is wrong: "forge-service's build (and `scripts/breaking-change.sh`) verifies against the version in the
  repository". 15 has no `breaking-change.sh` (it exists only in 14). The text was copied from
  `14-contracts-grpc/pacts/README.md`.
- Scenario: a reader runs `15-cdc-debezium/scripts/breaking-change.sh all` to reproduce the breaking scenarios in
  15 and gets "No such file or directory". Worse, they believe 15 has scenario coverage that it does not have.
- Fix: delete the parenthesis, or say "(in 14: `14-contracts-grpc/scripts/breaking-change.sh`)".

**I-6. `docs/adr/0002-autoscaling-keda-kafka-lag.md:40`: the ADR's Ordering CPU trigger contradicts the manifest.**
- What is wrong: the ADR says Ordering scales on "`cpu` (утилизация 60 %)". `12-scaling-operations/k8s/ordering.yaml:215-218`
  uses `type: cpu`, `metricType: AverageValue`, `value: 300m`. Its own comment says 60 % of the 100m request
  "would keep it at 6 replicas". `12-scaling-operations/docs/architecture.md:48` correctly says 300m.
- Scenario: a reader (or the textbook quoting the ADR) copies "Utilization 60 %" into a ScaledObject. With
  `requests.cpu: 100m`, an idle JVM sits above 60m, so Ordering stays pinned at maxReplicaCount 6 and its
  connection budget (ADR-0008) is spent permanently. That is exactly the failure the code comment describes.
- Fix: change the ADR line to "`cpu` AverageValue 300m per pod (not Utilization: 60 % of a 100m request keeps it
  at the maximum)".

**I-7. `docs/adr/0004-load-generation-gatling.md:35`: documents a system property the simulation does not read.**
- What is wrong: "Частоты — параметры (`-Dpeak=…`)". `PeakSaleSimulation.java:24-26` reads `warmRate`, `peakRate`
  and `peakSeconds`. `peak.sh:125` passes `-DpeakRate`.
- Scenario: the reader follows the ADR and runs
  `./mvnw -f 12-scaling-operations/load/pom.xml gatling:test -Dpeak=80` to reproduce the overload run. The
  property is ignored and the run uses the default 50/s. The "80/s overload" result never appears, and nothing
  says why.
- Fix: write `-DpeakRate=…` (and mention `-DwarmRate`, `-DpeakSeconds`).

### Minor

**M-1. `docs/adr/`: duplicate ADR numbers, an orphaned ADR and two templates.**
- What is wrong: two files share number 0000 (`0000-use-madr.md`, `0000-template.md`) and two share 0001
  (`0001-parent-inherits-spring-boot-starter-parent.md`, `0001-peak-sale-success-criteria.md`). `README.md` lists
  only the peak-sale 0001, but the root spec linked from the root README cites "ADR 0001" for the parent POM
  decision. `README.md:4` points to `template.md` (MADR front matter), while `0000-template.md` uses an older
  format that only the parent ADR follows.
- Scenario: the textbook cites "ADR-0001" and the reader lands on the wrong decision. The parent decision is
  invisible in the index.
- Fix: renumber the parent ADR (for example 0033, or list it in the index as "0001a, superseded numbering"), and
  delete `0000-template.md`.

**M-2. `platform/README.md:7,17`: profile list and components list are stale.**
- What is wrong: it names the profiles `minimal`/`full`/`scaling` only. `bootstrap.sh:7` accepts six (`mesh`,
  `delivery`, `supply-chain` are missing). The `components/` row omits `kyverno-audit` and `openbao-seal`.
- Scenario: a reader who wants 19 or 21 does not learn from the platform README that lighter profiles exist, and
  bootstraps `full` (8–10+ GB).
- Fix: list all six profiles with one line each.

**M-3. `docs/textbook/questions.md:145`: the same stale profile list as M-2** ("Профили `minimal`, `scaling`,
`full`"). Fix: name all six, or say "e.g.".

**M-4. `docs/start.md:32`: stale statement.** "Команды платформы (`platform/`) появятся в подпроекте 05." was
written at 01. The root start page gives no pointer to `platform/README.md` or `05-platform-gitops/docs/start.md`.
- Scenario: a reader starting from the root README finds no platform entry point.
- Fix: replace with a link to `platform/README.md`.

**M-5. `docs/domain.md:19,23-24`: the context map and event list do not match the code.**
- What is wrong: events `PaymentAuthorized`, `PaymentFailed`, `StockReservationFailed`, `ShipmentDispatched` and
  `OrderCancelled`, and the class `OrderSaga`, appear nowhere in the sources. 10/11/12 use `PaymentReserved`,
  `PaymentDeclined`, `StockUnavailable`, `DeliveryScheduled` etc., and the orchestrator is `Orchestrator`/`Sagas`.
  Line 26 allows simplification, but the domain page is the glossary the textbook will quote.
- Fix: align the names, or mark the list as "initial vocabulary; actual names per subproject".

**M-6. `docs/adr/0010-module-boundaries-and-events.md:54`: ambiguous path.**
- What is wrong: the same sentence uses a repo-root path (`13-modular-monolith/docs/modules/`) and then
  `docs/legacy-to-modular.md`. Read from the root, or relative to `docs/adr/`, that resolves to the non-existent
  `docs/legacy-to-modular.md`. The real file is `13-modular-monolith/docs/legacy-to-modular.md`.
- Other ADRs scoped to one subproject (0009:60, 0023:25, 0027:51-52, 0028:46-47, 0029:55-56, 0030:69-70,
  0031:55) use bare `scripts/…` paths. These are readable thanks to the scope line, but the convention is
  inconsistent.
- Fix: use repo-root paths in the central ADRs.

**M-7. Subproject-relative paths in start.md files whose commands run from the repo root.**
- Places: `15-cdc-debezium/docs/start.md:40,51`, `16-cqrs-event-sourcing/docs/start.md:48,59` and
  `17-workflow-orchestration/docs/start.md:53` (`target/drills/results.md`, `scripts/live.sh`). Every other
  command in these files is root-relative, and `docs/textbook/questions.md:164-167` says to run from the root.
- Scenario: the reader types `scripts/live.sh` at the root and gets "No such file or directory", or looks for
  `target/drills/` at the root.
- Fix: prefix with `15-cdc-debezium/` and so on.

**M-8. `docs/technology-catalog.md:1-3,247-254`: still a draft with open questions.** It is titled "черновик для
отбора" and ends with "Открытые решения для брейншторма" (Maven or Gradle, GitHub Actions or GitLab, …). All of
these were decided long ago, and the root README links it as the technology catalog. Fix: add a one-line
"historical, decisions made: see spec / ADRs" banner, or move the open-questions block into the spec.

## Phase A candidates

| Candidate | Verdict | Why |
|---|---|---|
| `17-workflow-orchestration/docs/start.md:65` platform/apps/values | rejected | Text is the glob `platform/apps/values*.yaml`; the flag `workflowOrchestration` exists in values.yaml / values-full / values-scaling |
| `18-fast-startup/docs/start.md:48` platform/apps/values | rejected | Same glob; `fastStartup` exists in those files |
| `_template/README.md:16` .github/workflows/NN- | rejected | Placeholder `NN-<name>.yml` in the naming table |
| `_template/README.md:28` .github/workflows/NN- | rejected | Placeholder in the copy instruction; `_template.yml` exists |
| `docs/adr/0010-module-boundaries-and-events.md:54` docs/legacy-to-modular.md | rejected as a broken path (the file exists under 13), kept as Minor M-6 | The path is relative to 13 in a central ADR; ambiguous, not missing |
| `docs/adr/0024-default-startup-path.md:12` docs/learning-notes.md | rejected | Written as "docs/learning-notes.md 18", i.e. 18's file, which exists; numbers match 18 learning-notes:17-21 |
| `docs/adr/0026-resilience-mesh-or-code.md:13` docs/learning-notes.md | rejected | "docs/learning-notes.md 19", which exists |
| `docs/textbook/questions.md:33` 08-resilience/publish | rejected | A GitHub check name (`workflow/job`), not a path |
| `docs/textbook/questions.md:145` platform/apps/values- | rejected as a path (glob `values-*.yaml`), but the sentence's content is stale: Minor M-3 | |

## Declined to judge

- Whether the measured figures in learning-notes, READMEs and ADRs (18 startup and RSS, 19/20 error rates, 21
  rotation times, 12 capacity of 50/s) are reproducible. They need real runs. The figures I checked are internally
  consistent: README ↔ learning-notes ↔ ADR-0024, and ADR-0008 budget/quota arithmetic ↔ manifests.
- `12-scaling-operations/docs/start.md:7-8,49`: the `scaling` profile now also deploys 13, 15, 16, 17 and 18. The
  stated first-sync time (10–20 min) and the measured capacity (50 orders/s) were taken before that. Needs a run on
  the current profile.
- `21-supply-chain-secrets/docs/start.md:13` ("full: 8–10+ ГБ"): full now includes Istio, Prometheus, Temporal,
  Kafka, Keycloak, OpenBao and Kyverno. `05-platform-gitops/docs/start.md:3` says 10+ GB. Actual memory needs a run.
- `05-platform-gitops/docs/start.md:13` uses the example `platform/bootstrap.sh full feat/05-platform-gitops`. If
  that branch was deleted after merge, Argo CD cannot sync it. I cannot check the remote.
- `docs/start.md:9-13`: the Resolver retry claims (429/502/503/504, 3 retries from 5 s, 5-minute cap) match the
  Maven Resolver `ConfigurationProperties` javadoc (default `429,502,503,504`, 5000 ms, 5 min). Not run.

## Coverage

- Read fully: root `README.md`, `docs/start.md`, `docs/domain.md`, `docs/technology-catalog.md`,
  `docs/textbook/questions.md`, `docs/adr/README.md`, `platform/README.md`, all 22 subproject `README.md` and all
  22 `docs/start.md`, `_template/README.md` and `_template/docs/start.md`, the contracts/ and pacts/ READMEs of
  14–16.
- ADRs: read 0000, 0001 (both), 0002, 0003 (decision), 0004, 0005, 0007, 0008, 0024, 0032 fully; 0010, 0012–0014,
  0020, 0026, 0029 in part. Checked against manifests, POMs and code.
- architecture.md: 06 and 10 read in part; 05, 12, 18 and 20 sampled via grep.
- learning-notes.md: sampled (01:288, 18:17-45/118-122, 22:27) and cross-checked numbers only. Not read end to
  end.
- Automated over every in-scope `.md`: relative-link resolution; existence of every repo path in backticks or code
  blocks; presence in sources of every CamelCase identifier cited in backticks (only domain.md names and generic
  JDK/framework terms were missing).
