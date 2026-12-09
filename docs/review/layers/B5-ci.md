# B5 — CI layer review (.github, renovate.json, .mvn)

Commit 3a1cd34. Static reading only; nothing was run.

## Findings

### Important

**I1. 19 has no job that saves the Maven cache, and 20 depends on that missing cache. Every run downloads from Maven Central, which is the 429 failure mode that #49 meant to close.**
- `.github/workflows/19-service-mesh.yml:54-59`: `verify` uses `./.github/actions/maven-cache` without `save: "true"` and runs `./mvnw ... verify` without `dependency:resolve-plugins`. No other 19 job saves either, so the key `maven-Linux-19-service-mesh-<hash>` is never written.
- `.github/workflows/20-progressive-delivery.yml:101-103`: e2e restores `subproject: 19-service-mesh`. It always misses the exact key and the `19-service-mesh-` prefix, so it falls back to `maven-Linux-`, which is whatever other subproject saved most recently.
- Scenario: a PR touching `pom.xml` or `platform/**` starts about 16 workflows at once. 19 verify, 19 e2e and 20 e2e each fetch nearly the full Spring Boot, Testcontainers and Jib tree from Central → HTTP 429 → "No plugin found for prefix 'jib'" or a resolution failure. This is the exact symptom in `docs/superpowers/specs/2026-12-08-22-followups-design.md:7-8`. The design (line 19) lists savers in "12, 14–18, 22" and leaves 19 out. ci-guard's header (`ci-guard.yml:4`) admits "19 without a saver - still fetch", but nothing fixes it, and `cache_plugins_check.py` only checks jobs that already save.
- Fix: in 19 `verify`, set `save: "true"` and add `dependency:resolve-plugins` to the Verify command. e2e (needs verify) and 20 then restore an exact key.

**I2. 20 builds 19's images from source but does not trigger on the root build files.**
- `.github/workflows/20-progressive-delivery.yml:9-21`: the paths are `20-progressive-delivery/**`, `19-service-mesh/**`, `platform/**` and the workflow file. Missing: `pom.xml`, `.mvn/**`, `mvnw`, `.github/actions/maven-cache/**`. The file's own header (line 4) says "it releases 19's images, built here from 19's sources", and those sources inherit the root `hephaestus-parent`.
- Scenario: a Renovate PR bumps Spring Boot in the root `pom.xml` and renames an Actuator/Micrometer metric or label. 19 runs and passes, because its e2e does not query Prometheus. 20 never runs, so its AnalysisTemplates and SLO burn-rate queries break silently, and main shows green while the reader's 20 path (canary analysis) is broken.
- Fix: add the same root entries 19 has (`pom.xml`, `.mvn/**`, `mvnw`, `mvnw.cmd`, `.gitattributes`, `.github/actions/maven-cache/**`).

### Minor

**M1. 22 keys its cache on a subproject with no POM, so the cache goes stale when 02 changes.**
- `.github/workflows/22-quality-gates.yml:74-77` with `.github/actions/maven-cache/action.yml:31`: the key is `hashFiles('pom.xml', '22-quality-gates/**/pom.xml')`. `22-quality-gates` contains no `pom.xml`, so the key is the root POM hash only, yet the job builds `02-rest-service`.
- Scenario: a dependency bump in `02-rest-service/catalog/pom.xml` → exact cache hit → actions/cache skips the save → every later strict-02 run downloads the new artifacts from Central until the root POM changes.
- Fix: add a `key-files` input to the action, or include `02-rest-service` in the hash for this job.

**M2. The comment "every commit on main gets built" is false. CROSS-CUTTING.**
- Location: `01-modern-java.yml:32`, and the same comment in `_template.yml`, 02–11, 13–17.
- With a `concurrency` group and `cancel-in-progress: false`, GitHub keeps only one pending run per group. Scenario: commits A, B and C land on main while A is running → B's run is cancelled and only A and C are built (and published).
- Fix: correct the comment ("the newest pending commit on main gets built; runs in progress are not cancelled"). Alternatively drop concurrency for push if every commit really must be built.

**M3. Phase A: `13-modular-monolith.yml:46`, job `checks`, has no `timeout-minutes`.** A hung `kubectl kustomize` (for example a remote base) would run for 6 h. Fix: `timeout-minutes: 10`, as the other `checks` jobs have.

**M4. Phase A: `15-cdc-debezium.yml:210`, job `publish-connect`, has no `timeout-minutes`.** A stuck Docker build or push would run for 6 h. Fix: `timeout-minutes: 20`.

**M5. `15-cdc-debezium.yml:236-237`: the GHCR tag uses `${{ github.repository_owner }}` without lowercasing.** `publish-image.yml:56` and `18-fast-startup.yml:222` lowercase it with `${GITHUB_REPOSITORY_OWNER,,}`. Scenario: the repo goes public and a reader forks it under an owner with capitals (e.g. `JaneDoe`) → `docker/build-push-action` fails with "repository name must be lowercase", and only on main. Fix: compute a lowercase owner in the "Short sha" step and use it in `tags`.

**M6. The Strimzi CRD check is pinned separately from the platform. CROSS-CUTTING (15, 16).**
- `15-cdc-debezium.yml:122-123` and `16-cqrs-event-sourcing.yml:123-124` download `strimzi-crds-1.2.0.yaml`. The step names claim "the CRDs of the platform's Strimzi", but the platform version lives in `platform/apps/values.yaml:15` with a Renovate marker, and neither workflow triggers on `platform/**`.
- Scenario: Renovate bumps `strimzi` to a version that drops or renames a field → 12 deploys the new operator, while 15 and 16 never run and would keep validating against 1.2.0.
- Fix: read the version from `values.yaml`, as 17 does at `17-workflow-orchestration.yml:107`, and add `platform/apps/values.yaml` to their paths.

**M7. Renovate's workflow regex manager covers only one tool.**
- `renovate.json:88-95` says "Tool versions pinned in workflow env, marked by '# renovate:' comments". Only `RENOVATE_VERSION` (`22-quality-gates.yml:58`) carries a marker.
- Unmanaged pins: `KUBECONFORM_VERSION` (`04-k8s-basics.yml:26`), `cosign-release: v2.6.1` (`21-supply-chain-secrets.yml:215`), `aquasec/trivy:0.67.2` (`21-supply-chain-secrets.yml:232,234`), and the Strimzi CRD URL (M6).
- Scenario: these never get update PRs, and the Trivy vulnerability database format or the cosign/Rekor API moves on → 21 publish breaks months later with no PR to explain it.
- Fix: add `# renovate:` markers, moving the versions into `env:`.

**M8. Third-party actions run with write tokens from mutable tags.**
- `docker/login-action@v3` (`publish-image.yml:44`, `15:220`, `18:211`, `21:207`), `docker/build-push-action@v6` (`15:231`) and `sigstore/cosign-installer@v3` (`21:213`) run in jobs that have `packages: write`, and in 21 also `id-token: write`.
- Scenario: a retagged or compromised action (the tj-actions incident of 2025) gets a token that can push to GHCR and sign as this repo's OIDC identity, which is what 21's keyless policy trusts. This is especially visible in the subproject that teaches supply-chain security.
- Fix: pin by commit SHA. Renovate already groups `digest` updates (`renovate.json:27`); add `helpers:pinGitHubActionDigests`.

**M9. The published image is rebuilt, not the one that was tested. CROSS-CUTTING (`publish-image.yml`, 21 publish).**
- `publish-image.yml:62-65` builds a fresh Jib image in a separate job. The base `jre.image` is the floating tag `eclipse-temurin:25-jre` (e.g. `06-service-communication/pom.xml:22`).
- `03-containers-ci.yml:99` claims "Only an image whose tests passed for every build method reaches the registry".
- Scenario: Temurin pushes a new `25-jre` between the images/e2e job and publish → the published digest has a base the tests never ran on.
- Fix: pin the base by digest, or push the tested image (`jib:build` in the test job, or `docker save`/`load` as 18 does).

**M10. `21-supply-chain-secrets.yml:224-241` pushes `sha-…` and `latest` before attesting and signing.** Scenario: a Fulcio or Rekor outage makes `cosign attest` fail → the unsigned image is already `latest` on GHCR, and anyone pulling it under the keyless policy (`21-supply-chain-secrets/k8s/policy/signed-images-keyless.yaml:25`) is rejected. Fix: push only the `sha-` tag, sign it, then add `latest` with `crane tag`/`cosign` after signing succeeds.

**M11. `21-supply-chain-secrets.yml:12-28`: the paths are missing `mvnw`, `mvnw.cmd` and `.gitattributes`.** Every Maven caller workflow lists these, and 21 runs `./mvnw` in e2e and publish. Scenario: a wrapper-script change (for example from Renovate's maven-wrapper manager) that breaks under the runner's shell is not caught by 21. Fix: add them.

**M12. upload-artifact versions are mixed: `@v4` at `13-modular-monolith.yml:89` and `14-contracts-grpc.yml:132`, `@v6` everywhere else, including the same workflows through `build-subproject.yml`.** Renovate opens major updates outside the "GitHub Actions" group (`renovate.json:24-28`, minor/patch/digest only), so this drift will not close by itself. There is no failure today. Fix: align on v6.

**M13. `05-platform-gitops.yml:34`: the step "Render App-of-Apps for both profiles" loops over three profiles (`minimal full scaling`).** It also only counts Applications without asserting anything, so an empty render passes. Fix: rename the step and assert a count per profile, as 19, 20 and 21 do.

**M14. Doc vs code: the design spec calls the guard workflow `pom-guard` and says it runs only `pom-check.sh`.** See `docs/superpowers/specs/2026-12-08-22-followups-design.md:22`. The workflow is `ci-guard.yml`, and it also runs `cache_plugins_check.py` and triggers on `.github/**`. Fix: one-line correction in the spec, or in its follow-up notes.

## Phase A candidates

- `.github/workflows/13-modular-monolith.yml:46` (no timeout): **confirmed**, Minor (M3).
- `.github/workflows/15-cdc-debezium.yml:210` (no timeout): **confirmed**, Minor (M4). The same job also has M5.
- `_template/README.md:16,28` (".github/workflows/NN- does not exist"): **rejected**. `NN-<name>.yml` is a placeholder for the copied workflow, not a path (B8's layer in any case).

## Declined to judge (needs a real run)

- `01-modern-java.yml:43`: `java-version: "27"` with Temurin on 2026-12-08, before JDK 27 GA. setup-java may need `27-ea`. The 01 plan says CI was green, but I could not verify without network access.
- `15-cdc-debezium.yml:124` and `16-cqrs-event-sourcing.yml:125`: `pip install` into the system Python on ubuntu-24.04 (PEP 668 "externally-managed-environment"). This depends on the current runner image.
- Fork PRs in 05, 12, 19, 20 and 21: whether Argo CD can fetch `pull_request.head.sha` from the upstream repo.
- Wait loops (`12:101-110`, `19:149-158`, `20:119-128`, `21:117-126`): whether an Application with an empty status can appear after the root reports Synced Healthy, which would let the loop break early.
- `.mvn/maven.config`: whether the `aether.transport.http.retryHandler.*` properties are honoured by the resolver in the Maven version used. `.mvn/wrapper/maven-wrapper.properties:3`: whether the Maven 3.10.0 distribution exists at that URL.
- `cancel-in-progress` behaviour for reusable-workflow publish matrices under rapid main pushes. I found no defect.

## Coverage

- Read fully: all 26 files in `.github/workflows/`, `.github/actions/maven-cache/action.yml`, `renovate.json`, `.mvn/maven.config`, `.mvn/wrapper/maven-wrapper.properties`, `22-quality-gates/scripts/test/cache_plugins_check.py`, `docs/superpowers/specs/2026-12-08-22-followups-design.md`.
- Sampled for cross-checks: `platform/apps/values.yaml` (versions block), `12-scaling-operations/load/pom.xml` (standalone, so 12 rightly omits the root `pom.xml` from its paths), the `03-containers-ci/catalog/pom.xml` image-it profile (it does run the `*ImageIT` tests), `21-supply-chain-secrets/k8s/kustomization.yaml` (pinned `sha-` tags), `jre.image` in subproject POMs, and the root `pom.xml` groupId (matches the cache exclusion `de/ibikus`).
- Not read: the scripts the workflows call (B7) and the manifests (B6).
