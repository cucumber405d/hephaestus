# 22-quality-gates Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A `quality` profile in the root POM (Error Prone + NullAway, PIT), strict on 02-rest-service, a findings report over the monorepo, a local SonarQube whose quality gate fails the job, Renovate config — with docs and numbers.

**Architecture:** Root POM profile `quality` appends Error Prone/NullAway to javac (annotation processors appended, generated sources excluded) and binds PIT; strictness comes from properties that 02 overrides. 22 holds scripts (versions, gate, report, sonar), `compose.yaml` (SonarQube Community), fixtures, docs and its workflow. Renovate is `renovate.json` at the root (GitHub App, no automerge).

**Tech Stack:** Maven 3.9, JDK 25, Spring Boot 4.1.2, JUnit 6; Error Prone, NullAway, JSpecify, PIT + pitest-junit5-plugin (versions pinned in Task 1), SonarQube Community Build 26.11.0.134175 (Docker), sonar-maven-plugin, Renovate.

**Spec:** `22-quality-gates/docs/superpowers/specs/2026-12-07-22-quality-gates-design.md`

## Global Constraints

- Without `-Pquality` every subproject builds exactly as before (no Error Prone, no PIT, no extra time).
- Strict 02: Error Prone ERROR-level checks and every NullAway finding fail the build; Error Prone WARNINGs only reported. Error Prone on main+test, NullAway on main only. NullAway scope `AnnotatedPackages=de.ibikus.appa.hephaestus`; 02's code carries `@NullMarked` (package-info) and `@Nullable`.
- Generated code (`target/generated-sources`: OpenAPI, MapStruct) excluded from Error Prone, NullAway and PIT.
- PIT in 02: unit tests only — `targetClasses` `…catalog.domain.*`, `…catalog.application.*`; `targetTests` the tests of those packages; no Spring contexts, no `*IT`, no Docker. Threshold from the measured baseline.
- SonarQube: Community Build 26.11.0.134175 in `22-quality-gates/compose.yaml`, own quality gate defined in the repository and applied through the API; the gate status is polled and ERROR fails the script/job. Token never printed or committed.
- Renovate: GitHub App, `renovate.json` at the root, weekly, grouped, Dependency Dashboard, **no automerge**, Helm chart `versions:` in `platform/apps/values.yaml` via a regex manager.
- English in code/POM/YAML/scripts; Russian in `docs/`; impact file per commit; Dmitry runs every Maven/Docker command (say how long).

## Review Focus

1. Modules with their own `annotationProcessorPaths` (MapStruct in 02, others) — the profile must append Error Prone/NullAway, not replace the processors. Test: Task 4 report runs every subproject with `-Pquality` and each still compiles.
2. Generated sources produce findings → noise/false failures. Test: Task 3 strict 02 run has zero findings under `target/generated-sources`.
3. A build without the profile changes. Test: Task 2 Step 4 (02 without `-Pquality`: no `-Xplugin:ErrorProne` in the effective POM, same test count).
4. PIT threshold not enforced. Test: Task 3 Step 4 (a planted surviving mutant fails the build).
5. Sonar gate red but job green. Test: Task 5 Step 4 (planted gate failure → `sonar.sh` exit 1).

---

### Task 1: Versions and gate — Error Prone on JDK 25, PIT with JUnit 6

**Files:** Create `22-quality-gates/scripts/versions.sh` (prints the latest release of `com.google.errorprone:error_prone_core`, `com.uber.nullaway:nullaway`, `org.jspecify:jspecify`, `org.pitest:pitest-maven`, `org.pitest:pitest-junit5-plugin`, `org.sonarsource.scanner.maven:sonar-maven-plugin` from Maven Central metadata), `22-quality-gates/scripts/gate.sh`.
**Interfaces:** Produces the pinned versions (root POM properties `error-prone.version`, `nullaway.version`, `jspecify.version`, `pitest.version`, `pitest-junit5.version`, `sonar-maven-plugin.version`) and the verdict for PIT + JUnit 6.

- [ ] Step 1: write `versions.sh` and `gate.sh`. The gate needs the profile, so it runs after Task 2: `./mvnw -f 02-rest-service/pom.xml verify -Pquality` in warn mode, then checks — Error Prone was active (the effective compiler args contain `-Xplugin:ErrorProne`, the build log has no Error Prone startup error), `catalog/target/pit-reports/index.html` exists with mutations > 0 and at least one KILLED. Prints `GATE OK` or the failed part.
- [ ] Step 2: Dmitry runs `versions.sh` (~10 s) → versions into Task 2.
- [ ] Step 3: after Task 2, Dmitry runs `gate.sh` (~5 min): prints `GATE OK` or which part failed (Error Prone startup on JDK 25 → add `--add-exports`/`--add-opens` to `.mvn/jvm.config`; PIT/JUnit 6 → try the next plugin release, else stop and ask).

### Task 2: Root POM profile `quality`

**Files:** Modify `pom.xml` (properties, profile `quality`), `.mvn/jvm.config` (javac `--add-exports`/`--add-opens` for Error Prone; harmless without it). Test: `22-quality-gates/scripts/test/pom-check.sh` (python: parses `pom.xml`).
**Interfaces:** Properties used by subprojects: `quality.nullaway.level` (default `WARN`), `quality.errorprone.failOn` (default none: `-XepAllErrorsAsWarnings`), `quality.pit.threshold` (default `0`), `quality.pit.targetClasses`, `quality.pit.targetTests` (default `de.ibikus.appa.hephaestus.*`).

- [ ] Step 1: pom-check (RED): profile `quality` exists; maven-compiler-plugin in it has `annotationProcessorPaths` with `combine.children="append"` containing error_prone_core and nullaway; compilerArgs contain `-XDcompilePolicy=simple`, `--should-stop=ifError=FLOW`, `-Xplugin:ErrorProne` with `-XepExcludedPaths:.*/target/generated-sources/.*`, `-Xep:NullAway:${quality.nullaway.level}`, `-XepOpt:NullAway:AnnotatedPackages=de.ibikus.appa.hephaestus`, `-XepOpt:NullAway:JSpecifyMode=true`; NullAway off for test sources (the `default-testCompile` execution adds `-Xep:NullAway:OFF`); pitest-maven with pitest-junit5-plugin, `mutationThreshold=${quality.pit.threshold}`, `excludedTestClasses` `*IT`, `exportLineCoverage`/`timestampedReports=false`; jspecify dependency (provided) only in the profile; no profile-less change to `<build>`.
- [ ] Step 2: implement. Step 3: pom-check GREEN.
- [ ] Step 4: Dmitry (~4 min): `./mvnw -f 02-rest-service/pom.xml verify` (no profile) and `help:effective-pom` → no `ErrorProne` in the default build; same test count as before. Then Task 1 Step 3.
- [ ] Step 5: commit.

### Task 3: 02 strict

**Files:** Modify `02-rest-service/pom.xml` (properties: `quality.nullaway.level=ERROR`, `quality.errorprone.failOn` = errors fail, `quality.pit.targetClasses`/`targetTests` = domain + application, `quality.pit.threshold` = baseline), `02-rest-service/catalog/src/main/java/**/package-info.java` (`@NullMarked`), code fixes, new unit tests.

- [ ] Step 1: Dmitry runs 02 with `-Pquality` in warn mode (~5 min) → findings list + PIT baseline into the ledger.
- [ ] Step 2: fix findings (no suppression without a reason comment); add unit tests for survived mutants worth killing.
- [ ] Step 3: set strict properties; threshold = achieved score rounded down to 5 (spec: from the measured baseline).
- [ ] Step 4: planted checks (not committed): a `null` dereference in a domain class → build fails with NullAway; a removed assertion → PIT below threshold → build fails. Then the real run green (~5 min).
- [ ] Step 5: commit.

### Task 4: Monorepo report

**Files:** Create `22-quality-gates/scripts/report.sh` (for each `NN-*/pom.xml`: `./mvnw -f … -Pquality -DskipTests compile test-compile` in warn mode, log to `target/report/NN.log`), `22-quality-gates/scripts/report.py` (logs → Markdown table: subproject, Error Prone warnings by check (top 3), NullAway warnings, build result), fixture `scripts/test/report-fixture/` + `report-fixture.sh`.

- [ ] Step 1: fixture test (RED): two sample logs → expected table. Step 2: implement `report.py`. Step 3: GREEN.
- [ ] Step 4: Dmitry runs `report.sh` (~30–60 min) → table into learning-notes. Every subproject must still compile (Review Focus 1). Step 5: commit.

### Task 5: SonarQube gate

**Files:** Create `22-quality-gates/compose.yaml` (`sonarqube:26.11.0.134175-community`, embedded H2 — evaluation store, fine for an ephemeral analysis), `22-quality-gates/sonar/quality-gate.json` (conditions on overall code: coverage ≥ value from the baseline, new bugs/vulnerabilities = 0, reliability/security rating A), `22-quality-gates/scripts/sonar.sh <subproject>` (up → wait `api/system/status` UP → change default admin password from a generated value in a private temp dir → user token → apply the gate → `mvn verify sonar:sonar` with JaCoCo XML → poll `api/ce/task` and `api/qualitygates/project_status` → exit 1 on ERROR; prints no secret), `scripts/sonar_gate.py` (status JSON → verdict) + fixture test.

- [ ] Step 1: fixture (RED): `project_status` JSON OK/ERROR → exit 0/1 with failed conditions named. Step 2: implement. Step 3: GREEN.
- [ ] Step 4: Dmitry (~10 min): `sonar.sh 02-rest-service` → gate OK; planted failure (raise the coverage condition above the measured value via env) → exit 1. Step 5: commit.

### Task 6: CI and Renovate

**Files:** Create `.github/workflows/22-quality-gates.yml` (paths: `22-quality-gates/**`, `02-rest-service/**`, `pom.xml`, `.mvn/**`, the workflow; jobs: `checks` (fixtures, pom-check, `npx --yes renovate --version` not needed → `npx --yes --package renovate -- renovate-config-validator renovate.json`), `strict-02` (`./mvnw -f 02-rest-service/pom.xml verify -Pquality`, uploads PIT report), `sonar` (service container SonarQube, `sonar.sh 02-rest-service`)), `renovate.json`.

- [ ] Step 1: Renovate config validated in `checks` (RED before the file exists). Step 2: implement both files. Step 3: push; CI green; Dmitry installs the Renovate App (one-time) after merge.
- [ ] Step 4: commit.

### Task 7: Docs

**Files:** `22-quality-gates/{README.md,docs/start.md,docs/architecture.md,docs/learning-notes.md}` (report table, 02 before/after, PIT score, Sonar result, overview of E2E on kind in 04–21), `docs/adr/0031-quality-gates.md`, `docs/adr/0032-renovate.md`, ADR registry, root README row/badge, `docs/textbook/questions.md` (section «Качество»).

- [ ] Step 1: write; Step 2: commit; then final review, PR.
