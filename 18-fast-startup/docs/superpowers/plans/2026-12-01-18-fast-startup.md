# 18-fast-startup Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The 02 catalog in four start variants (jvm, aot, aot-spring, native) plus `aot-trained`, with benchmarks, a GC comparison, JFR and a scale-out drill on kind — numbers explained in the textbook.

**Architecture:** One Maven module copied from 02; variants differ only in how the image is built and started (multi-stage Dockerfiles, AOT caches trained against a real PostgreSQL by `scripts/build-images.sh`). Measurement scripts write markdown + CSV under `target/`; their parsers have fixture self-tests.

**Tech Stack:** Java 25 (Temurin), Spring Boot 4.1.2, GraalVM Community 25, Docker Compose, oha (load), kind + Argo CD + Envoy Gateway + CNPG, GitHub Actions.

**Spec:** `18-fast-startup/docs/superpowers/specs/2026-12-01-18-fast-startup-design.md`

## Global Constraints

- Package `de.ibikus.appa.hephaestus.fs.catalog`; artifact `fs-catalog`; parent `hephaestus-parent`; 02 is not modified.
- Variants (exact names): `jvm`, `aot`, `aot-spring`, `native`, `aot-trained` (local only); image `hephaestus/fs-catalog:<variant>`; CI image `ghcr.io/cucumber405d/hephaestus/fs-catalog-<variant>`.
- JVM runtime image `eclipse-temurin:25-jre`, build `eclipse-temurin:25-jdk`; native build `ghcr.io/graalvm/native-image-community:25`; user 1000, read-only rootfs.
- Every JVM variant runs the extracted jar (`-Djarmode=tools extract`); `aot*` start with `-XX:AOTCache=/app/app.aot -Xlog:aot` (smoke greps the cache-loaded line).
- Main bench pins `-XX:+UseG1GC` on JVM variants; limits 2 CPU / 512 MiB (native also 128 MiB); 5 cold starts per variant.
- Compose port 18080; namespace `hephaestus-18`; host `fs.localtest.me` with path prefixes `/jvm`, `/aot`, `/aot-spring`, `/native`; platform flag `fastStartup: false`.
- English in code/scripts/YAML; docs in Russian; impact file per commit (CLAUDE.md).
- Dmitry runs every build; commands to him as one loop with output to files under `target/`.

## Review Focus

1. An AOT cache that is silently not used (other JDK, classpath differs from training) → the variant's smoke fails, not a slower number in the table (Task 3).
2. Native starts but a reflective path fails: `PATCH` merge-patch, `/v3/api-docs`, `If-None-Match` → 304, search with Specifications, `Idempotency-Key` replay → e2e hits each on every variant (Task 4).
3. A variant killed by its memory limit during bench (OOMKilled, 128 MiB native run) → recorded as `OOM` in the table, the bench goes on (Task 5).
4. Bench runs that see different data (idempotency rows, items from the previous run) → database reset before each variant (Task 5).
5. Windows Git Bash: CRLF from python, MSYS path rewriting, argv length → parsers read files, `tr -d '\r'`, `MSYS_NO_PATHCONV=1` around docker (Tasks 4–7, fixture tests).

---

### Task 1: The catalog in 18

**Files:** Create `18-fast-startup/pom.xml` (from 02's parent POM: mapstruct, springdoc, openapi validator versions), `18-fast-startup/catalog/**` (copy of `02-rest-service/catalog`, package renamed, artifact `fs-catalog`), `compose.yaml` (postgres:17 db `catalog` + service `catalog` image `hephaestus/fs-catalog:${VARIANT:-jvm}` on 18080).

- [ ] **Step 1:** Copy, rename package and artifact, keep every 02 test (32 test classes) unchanged except the package.
- [ ] **Step 2 (Dmitry):** `./mvnw -f 18-fast-startup/pom.xml verify` → all copied tests PASS. Commit `feat(18): the 02 catalog as the subject of 18`.

### Task 2: Native readiness — hints and build profiles

**Files:** Create `catalog/src/main/java/.../fs/catalog/NativeHints.java` (`RuntimeHintsRegistrar`, registered with `@ImportRuntimeHints` on `CatalogConfiguration`), test `NativeHintsTest`; modify `catalog/pom.xml`: `native-maven-plugin` (version from Boot BOM) and a profile `spring-aot` running `spring-boot:process-aot` for the JVM.

**Interfaces:** Produces Maven profiles `native` (Boot's own) and `spring-aot`; resource `static/catalog-api.yaml` registered as resource hint.

- [ ] **Step 1:** `NativeHintsTest` with `RuntimeHintsPredicates`: `resource().forResource("static/catalog-api.yaml")`, reflection on the merge-patch input types used by `MergePatchParser` (exact types from the code), and whatever a first native build reports missing (Task 3 feeds back here; each new hint gets a predicate line).
- [ ] **Step 2 (Dmitry):** RED → implement `registerHints(RuntimeHints, ClassLoader)` → GREEN; `-Pspring-aot package` produces `target/spring-aot/main/sources`. Commit `feat(18): runtime hints and AOT build profiles`.

### Task 3: Images — four Dockerfiles and trained AOT caches

**Files:** Create `docker/jvm.Dockerfile`, `docker/aot.Dockerfile`, `docker/aot-spring.Dockerfile`, `docker/native.Dockerfile`, `scripts/build-images.sh`, `scripts/lib.sh` (shared helpers: `compose`, `code`, `wait_ready`, `json`), `catalog/src/main/resources/application-training.yaml` only if needed for exit behaviour.

**Interfaces:**
- `build-images.sh [variant...]` (default: jvm aot aot-spring native; `aot-trained` on request) → images `hephaestus/fs-catalog:<variant>`; build time per variant to `target/build-times.csv` (`variant,seconds`).
- AOT build = stage image `fs-catalog:<variant>-base` (extracted jar; aot-spring with `-Pspring-aot` and `-Dspring.aot.enabled=true`) → training container against Compose postgres with `-XX:AOTCacheOutput=/cache/app.aot -Dspring.context.exit=onRefresh` (aot-trained: no exit, `oha` load 30 s, then `docker stop` with 30 s grace) → `docker cp` → final image `FROM …-base` + `COPY app.aot /app/app.aot`.
- Native: `-Pnative native:compile` in the GraalVM image, runtime `gcr.io/distroless/base-debian12:nonroot` (builder may pick another glibc base; ledger it).

- [ ] **Step 1:** `scripts/test/aot-log-fixture.sh` — `aot_loaded <logfile>` true on a recorded "Opened AOT cache" line, false on a log of a JVM with a mismatched classpath (both log excerpts as fixtures).
- [ ] **Step 2:** Implement; smoke in `build-images.sh`: each `aot*` image started once with `-Xlog:aot`, `aot_loaded` must hold, else the build fails with the log tail.
- [ ] **Step 3 (Dmitry):** `scripts/build-images.sh` → five images; native build failures feed Task 2 hints (loop until it starts). Commit `feat(18): four start variants as images, AOT caches trained against PostgreSQL`.

### Task 4: e2e — the same API smoke against every variant

**Files:** Create `scripts/e2e.sh`.

- [ ] **Step 1:** For each variant (default all four; `VARIANTS=` overrides): fresh Compose, wait ready, then: create category + item (201), `GET` with ETag then `If-None-Match` → 304, `PATCH` merge-patch with `If-Match` → 200, search with filters → expected hit, `POST` with the same `Idempotency-Key` twice → same id, `/v3/api-docs` → 200 JSON, unknown id → 404 problem+json; prints `E2E OK <variant>` per variant and `E2E OK`.
- [ ] **Step 2 (Dmitry):** `SKIP_BUILD=true scripts/e2e.sh` → `E2E OK`. Commit `feat(18): e2e smoke across the start variants`.

### Task 5: Bench

**Files:** Create `scripts/bench.sh`, `scripts/bench_report.py` (CSV → markdown), `scripts/test/bench-report-fixture.sh`.

**Interfaces:** `bench.sh [variant...]` → `target/bench/<time>/raw.csv` (`variant,run,ready_ms,started_ms,rss_start_mib,rss_load_mib,rps,p99_ms,oom`), `warmup.csv` (`variant,second_bucket,rps`), `results.md` (medians, min–max, image size MiB, build seconds from `target/build-times.csv`).

- [ ] **Step 1:** Fixture test of `bench_report.py`: given a raw.csv with 5 runs × 2 variants and one OOM run → medians and an `OOM` cell exactly as expected (fixture files committed).
- [ ] **Step 2:** Implement `bench.sh`: per variant: DB reset (`drop/create` via psql), 5 × (`docker run` with `--cpus 2 --memory 512m`, `-XX:+UseG1GC` for JVM variants, ready = first 200 from readiness polled every 50 ms, RSS from `docker stats --no-stream`), then 60 s `oha` mixed load (list+filter, get with ETag, create with key) recording per-5-s rps for the warm-up curve, then 60 s measured load → rps/p99; native also with `--memory 128m`; OOMKilled from `docker inspect` → `oom=1`.
- [ ] **Step 3 (Dmitry):** fixture OK; `scripts/bench.sh jvm native` once as a dry run (numbers not final). Commit `feat(18): benchmark of the start variants`.

### Task 6: GC and JFR

**Files:** Create `scripts/gc.sh`, `scripts/jfr.sh`, `scripts/jfr_summary.py`, `scripts/test/jfr-summary-fixture.sh`.

**Interfaces:** `gc.sh` → `target/gc/<time>/results.md`: rows `jvm+G1`, `jvm+ZGC`, `jvm+Serial@256MiB`, `jvm+default-ergonomics` (no GC flag, 512 MiB/2 CPU — row records which GC the JVM chose from `-Xlog:gc*` first line), `aot+ZGC` (column "AOT cache loaded": no); columns rps, p99, RSS, GC pauses p50/max (from JFR `jdk.GarbageCollection`). `jfr.sh <variant>` → `.jfr` + `summary.md` (top 10 hot methods `jdk.ExecutionSample`, top 10 allocation sites, GC pause stats); native run with `--enable-monitoring=jfr` must produce a non-empty recording.

- [ ] **Step 1:** Fixture test: `jfr_summary.py` on a committed `jfr print --json` excerpt → exact top-3 methods and pause stats.
- [ ] **Step 2:** Implement; JFR via `-XX:StartFlightRecording=duration=90s,filename=/tmp/rec.jfr,settings=profile`, copied out with `docker cp`; parsing with `jfr print --json` in the JDK image.
- [ ] **Step 3 (Dmitry):** fixtures OK, one `gc.sh` dry run. Commit `feat(18): GC comparison and JFR summaries`.

### Task 7: Platform and the scale drill

**Files:** Create `k8s/` (kustomize: `app/database.yaml` CNPG cluster `fs-db`, `app/services.yaml` four Deployments+Services `catalog-<variant>`, `app/route.yaml` HTTPRoute `fs.localtest.me` with URLRewrite of the prefix, `overlays/local`), `scripts/deploy-local.sh`, `scripts/scale-drill.sh`, `scripts/scale_report.py` + fixture test, `platform/apps/templates/fast-startup.yaml`, flag `fastStartup: false` in `platform/apps/values.yaml`.

**Interfaces:** `scale-drill.sh [variant...]` → `target/scale/<time>/results.md`: per variant: pod create→Ready seconds for each of 3 new pods (from `creationTimestamp` and the Ready condition's `lastTransitionTime`), errors and p99 through the gateway during the 60 s window after `kubectl scale --replicas=4`. Limits: native requests 64Mi/limit 128Mi; JVM 384Mi/640Mi; startupProbe native `periodSeconds: 1`, JVM `periodSeconds: 2, failureThreshold: 90`.

- [ ] **Step 1:** `kubectl kustomize 18-fast-startup/k8s` renders `Cluster:1 Deployment:4 Service:4 HTTPRoute:1`; scale_report fixture test (kubectl JSON excerpt → exact seconds).
- [ ] **Step 2 (Dmitry):** `deploy-local.sh && scale-drill.sh` → table with four rows. Commit `feat(18): on the platform with a scale-out drill (flag fastStartup off)`.

### Task 8: CI

**Files:** Create `.github/workflows/18-fast-startup.yml`: `verify` (maven-cache save) → `checks` (exec bits, all fixture tests, kustomize render counts) → `images` (build-images.sh jvm aot aot-spring; separate job `native` with `timeout-minutes: 60`) → `e2e` (needs both; images passed as `docker save` artifacts) → `publish` on main (four images, `fail-fast: false`). Paths as 17 incl. `platform/apps/values.yaml`.

- [ ] **Step 1:** YAML parses; scripts 100755 in git. Commit `ci(18): verify, images incl. native, e2e, publish`.

### Task 9: Numbers, docs, ADRs (checkpoint before merge)

**Files:** Create `README.md`, `docs/start.md`, `docs/architecture.md` (variants, what each caches, build pipeline as Mermaid), `docs/learning-notes.md` (bench, GC, scale tables from Dmitry's run; "where the difference comes from"; native pitfalls met in Task 2/3; JFR/JMC how-to; ergonomics trap; ZGC vs AOT cache in 25; CRaC, Buildpacks, Oracle GraalVM PGO, Leyden roadmap for comparison); `docs/adr/0023-images-by-dockerfile-with-training.md`, `0024-default-startup-path.md`; registry; root README badge; `docs/textbook/questions.md`.

- [ ] **Step 1 (Dmitry, one loop):** `build-images.sh all && e2e.sh && bench.sh && gc.sh && jfr.sh aot && jfr.sh native && deploy-local.sh && scale-drill.sh`.
- [ ] **Step 2:** Write docs and ADR-0024 from those numbers. Commit `docs(18): numbers, analysis, ADR-0023/0024`.
