# Global review — reviewer brief (shared by B1–B9)

Repository: read-only copy at /home/claude/review/repo (git main, commit 3a1cd34). A learning monorepo "Hephaestus":
22 numbered subprojects (Java 25, Spring Boot 4, Maven; kind + Argo CD platform in platform/; GitHub Actions). It will
become the source of a textbook (code quoted live from the repo) and later public. Docs are in Russian.

## Rules
- Read only. Do not run Maven, Docker or network calls. Do not print secrets (passwords, tokens) — name the key only.
- **Snapshot rule:** each subproject is a step of a learning path as written. A finding is a real defect INSIDE the
  subproject: a bug, a flaky test, a broken command for the reader, a doc/ADR statement contradicted by the code, a
  security problem. "An early subproject does not do what a later one does" without a failure is NOT a finding.
  A defect repeated identically across subprojects: report each place, mark it CROSS-CUTTING.
- **Severity by effect:** Important = (a) breaks the service or loses data (race, lost message, non-idempotent consumer,
  wrong transaction boundary), (b) breaks the reader's path (a start.md command that cannot work, flaky test, setup that
  only works on the author's machine), or (c) a doc/ADR statement contradicted by the code. Critical = the same, but
  silent, widespread, data loss or security. Minor = style, suboptimal without a failure, improvements.
- Every finding: severity, `path:line`, what is wrong, a concrete failure scenario (input/condition → wrong result),
  suggested fix. No finding without a scenario. Prefer 10 verified findings over 50 guesses.
- Phase A candidates (static scan) are in /home/claude/review/phase-a.txt — confirm or reject the ones in your layer.

## Output
Write ONE Markdown file /home/claude/review/out/<ID>.md:
1. `## Findings` — table or list, ranked Critical → Important → Minor.
2. `## Phase A candidates` (if any in your layer) — confirmed / rejected with one line why.
3. `## Declined to judge` — what needs a real run.
4. `## Coverage` — which directories you read fully, which you sampled.
Keep it under ~400 lines. English.

## Layer checklists
- **Java + tests (B1–B4):** correctness and error handling; concurrency; transactions, idempotency, outbox/consumer
  semantics; security (secrets, input validation, authz); resources and timeouts on remote calls; configuration
  (wrong defaults, profiles); tests: do they test behaviour, flakiness (time, randomness, ordering, sleeps), ITs that
  cannot fail; consistency with the subproject's ADRs and docs/architecture.md.
- **CI (B5):** triggers and paths filters (a change that should run a workflow and does not), permissions, secrets
  handling, timeouts, caching (Maven cache saved/restored, plugins), retries/flakes, reusable workflows inputs,
  pinned versions, jobs that can pass without testing anything.
- **Platform & manifests (B6):** platform/ (Argo CD app-of-apps, sync waves, profiles values-*.yaml), subproject
  k8s/ manifests, Helm values, Kustomize, compose*.yaml: probes, resources, ordering/waves, images and tags,
  securityContext, healthchecks and depends_on conditions, ports, things that only work on one machine.
- **Scripts (B7):** *.sh and *.py outside target/: failure handling (set -euo pipefail, unchecked waits/loops, `|| true`
  hiding errors), quoting, Git Bash on Windows vs Linux CI, cleanup/traps, idempotency of re-runs, secrets in output.
- **Documentation (B8):** README.md, docs/start.md, docs/architecture.md, docs/learning-notes.md of every subproject,
  docs/adr/, root README and docs/: commands that cannot work, paths that do not exist, claims contradicted by code
  or config (versions, numbers, behaviour), broken links. Sample-check claims against code.
- **Cross-cutting Java (B9):** do NOT read everything; sample each subproject's main services and config to find the
  SAME problem repeated across subprojects (HTTP/gRPC client timeouts, retry configuration, error mapping, Kafka
  consumer error handling, transaction boundaries, logging of secrets, Testcontainers usage, test flakiness patterns).
