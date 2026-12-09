# B7 — Scripts (*.sh, *.py outside target/)

Reviewer B7. Read only. Files in scope: 132 shell scripts + 16 Python files (10,058 lines) under the subprojects'
`scripts/`, `platform/`, `22-quality-gates/scripts/`, and `15/16 k8s/app/schema-init/`. `docs/review/scripts/` does not
exist in this copy (commit 3a1cd34).

Overall: the scripts are well above average. Almost all use `set -euo pipefail` (or `-Eeuo` plus an ERR trap that
names the line), wrap curl status reads in `|| true`, guard waits with a check afterwards, keep secrets in files (21,
22), and translate paths for Git Bash. Most findings are about **re-running** a script against state left by a previous
run, and checks that can **pass without measuring anything**.

## Findings

### Important

**I1. 13 e2e.sh cannot be re-run against a stack kept with `KEEP_STACK=true` (the decommission is persisted)**
- `13-modular-monolith/scripts/e2e.sh:46` (`compose up -d --wait`, no `down -v` first) and `:54`
  (`scripts/cutover.sh before > /dev/null`).
- What is wrong: unlike 06–11, 16 and 17, 13's e2e does not reset the stack first. A finished run leaves the monolith
  decommissioned in its database (`forge.lifecycle.decommissioned`). `Cutover.route(false)` then refuses with
  "the local forge is decommissioned: no way back"
  (`13-modular-monolith/modular/src/main/java/.../migration/internal/Cutover.java:33-34`).
- Scenario: `KEEP_STACK=true scripts/e2e.sh` (start.md:16 suggests that flag), then
  `SKIP_BUILD=true scripts/e2e.sh` → `cutover.sh before` gets HTTP 4xx → `post` returns 1 → `set -e` ends the script.
  The only output is `cutover: /admin/forge/cutover -> HTTP 409`. `fail()` never runs, so no logs are printed.
- Fix: run `compose down -v >/dev/null 2>&1 || true` before line 46, as 16/17 do. Also call `cutover.sh before` with
  `|| fail "before"`.

**I2. 13 live.sh only works once per deployment; start.md does not say so**
- `13-modular-monolith/scripts/live.sh:34` (`scripts/cutover.sh before`), and `docs/start.md:37`.
- What is wrong: the same persisted decommission as I1, but on kind. The CNPG `monolith-db` keeps
  `decommissioned=true`, and neither Argo CD nor `deploy-local.sh` resets it.
- Scenario: `live.sh` passes once. A second `live.sh` (or one after `deploy-local.sh`) fails at line 34 with
  "no way back" and prints nothing else (`set -e`, no `fail`). The reader cannot recover without deleting the cluster or
  its database.
- Fix: have `live.sh` check `cutover.sh state` first and stop with a clear message ("already decommissioned: recreate
  monolith-db / redeploy 13"). Alternatively give `deploy-local.sh` a reset (delete and recreate `cluster/monolith-db`)
  and document it in start.md.

**I3. 14 register-schemas.sh is not idempotent, so a second `compose up` on a kept stack fails at schema-init**
- `14-contracts-grpc/scripts/register-schemas.sh:23-35`, used by `14-contracts-grpc/compose.yaml:41-52`.
  `14-contracts-grpc/scripts/e2e.sh:58` runs `up -d --wait` without `down -v`.
- What is wrong: when the artifact exists, the script always POSTs `/versions` with the same version (1.1.0).
  Apicurio answers 409 and the script exits 1. Apicurio is in-memory but keeps running when the stack is kept.
  Compose starts the exited `schema-init` container again on `up`, and ordering/forge-service depend on
  `service_completed_successfully`.
- Scenario: `KEEP_STACK=true scripts/e2e.sh`, then `SKIP_BUILD=true scripts/e2e.sh` (both flags are listed in
  start.md:43) → `register forge.requests-value ... HTTP 409` → `compose up --wait` fails → "FAIL compose up".
- The copies in 15 and 16 already fix this: they check `versions/$VERSION` first and say "Running it again is
  harmless". 14 is the only copy left behind.
- Fix: port the 15 check (`GET $API/$artifact/versions/$VERSION` = 200 → skip), or add `compose down -v` before `up`
  in 14's e2e.sh.

**I4. 12 peak.sh: the lag check passes when the lag cannot be read**
- `12-scaling-operations/scripts/peak.sh:55-58` (`total_lag`), used at `:140` (samples) and `:207-208` (recovery
  check).
- What is wrong: `kafka ... 2>/dev/null | awk '... END { print sum + 0 }'` prints `0` when `kubectl exec` or
  `kafka-consumer-groups.sh` fails (empty input). The pipeline's failure status is lost inside `[ "$(total_lag)" -eq 0 ]`.
- Scenario: the broker pod is restarting, is named differently than `platform-dual-role-0`, or the describe call times
  out under peak load → every sample shows `lag=0`, and the recovery step prints "ok lag back to 0" without having
  read a single offset. That check of ADR-0001/0005 cannot fail in that case.
- Fix: in `total_lag`, keep the command's output and status, e.g.
  `out=$(kafka ... ) || { echo "?"; return 1; }`. Treat a non-numeric result as a failure in the recovery loop
  (`bad "lag unreadable"`). Do the same for `group_lags` in the sampler.

**I5. 11 e2e.sh: `curl -fs | grep -q` on a whole Tempo trace can make a passing check fail (flaky; conditional)**
- `11-observability/scripts/e2e.sh:222` (`curl -fs "$TEMPO/api/traces/$t" | grep -q '"name":"saga timeout"'`).
- What is wrong: under `pipefail`, `grep -q` exits on its first match. If curl is still writing, it gets EPIPE and
  exits 23, and the `if` condition is false even though the span is there. 06's e2e.sh:69 already documents this trap
  and captures first. Here it is applied to the largest response in the repo: an orchestration trace across four
  services, with resource attributes, the timeout and the compensations. That can exceed the 64 KiB pipe buffer, and
  then the race happens on almost every attempt.
- Scenario: the trace JSON is > 64 KiB and "saga timeout" appears early → all 30 retries fail → "FAIL the timeout
  should continue the saga's single trace", although Tempo has the span.
- Fix: `body=$(curl -fs "$TEMPO/api/traces/$t") && grep -q '"name":"saga timeout"' <<<"$body"`. The same pattern on
  small responses (lines 100, 256, 257, and 06/19 compose-e2e lines 54/64/66) is low risk but worth the same change
  for consistency. Whether the trace really exceeds 64 KiB needs a run (see "Declined to judge").

### Minor

**M1. Waits that give up without saying so (CROSS-CUTTING, measurement scripts)**: the next step runs against an app
that never became ready, and the numbers it writes look like real results.
- `03-containers-ci/scripts/compare-images.sh:42-48`: after 600×0.2 s without readiness, `ready_s` (~120+ s) and
  the memory value go into the table as a normal row. Fix: stop or mark the row (`timeout`) when the loop runs out.
- `18-fast-startup/scripts/build-images.sh:53-58` (aot-trained): if the app is not ready within 120 s, the 30 s of
  training load hit nothing. k6's `load.js` has no thresholds, so k6 exits 0. The cache is then built without method
  profiles, `AOTMode=on` verification still passes, and the script prints "ok aot-trained". Fix: check readiness
  after the loop and fail; optionally check the k6 summary for successful requests.
- `18-fast-startup/scripts/memory-probe.sh:21-25`: same. The NMT samples come from an app that is not ready or has
  died. Fix: check after the loop.
- `18-fast-startup/scripts/recorded.sh:24-29`: same, partly mitigated: a container that died is reported as
  `died (...)`, but a slow start (still running after 120 s) is measured under load as if ready.
- `19-service-mesh/scripts/deploy-local.sh:34-39`: the wait for terminating pods gives up after 180 s without a
  message. e2e check 2 (`uncaptured`, which lists every pod, terminating ones included) then fails with a misleading
  cause. Fix: warn or fail after the loop.
- `09-events-kafka/scripts/e2e.sh:56-63` (`wait_ready`): never fails. A replica that does not start shows up later as
  "3 instances should own one partition each, owners=2". Fix: fail inside `wait_ready`, as 10/11/17 do.

**M2. 18 gc.sh: a missing image is reported as "died"**
- `18-fast-startup/scripts/gc.sh:41-67` calls `recorded` inside `$(...)`. Outside POSIX mode, bash clears `-e` in
  command substitutions, so a failing `dock run -d` (for example, `hephaestus/fs-catalog:aot` not built: the default
  `build-images.sh` builds jvm/aot/aot-spring/native, but a reader may have built only `jvm`) does not stop the
  function. The row then says `died (OOMKilled )` (the inspect of a nonexistent container returns nothing). The ERR
  trap does print "FAIL line 23" lines, but the script ends with "GC OK".
- Fix: check `dock image inspect` for the images up front (as bench.sh:56 does), or `shopt -s inherit_errexit`.

**M3. 20 inner-loop.sh writes to `target/` without creating it**
- `20-progressive-delivery/scripts/inner-loop.sh:16,22` redirect to `target/inner-loop*.log`. 20 has no pom.xml, so
  `target/` exists only if e2e.sh, drill.sh or gen-slo.sh --check ran first.
- Scenario: fresh clone → `deploy-local.sh` → `inner-loop.sh` (its own section in start.md:66) → the redirection fails
  and the script reports "FAIL warm-up run (target/inner-loop-warmup.log)", a file that does not exist. Fix: add
  `mkdir -p target`.

**M4. 14 breaking-change.sh uses GNU-only sed**
- `14-contracts-grpc/scripts/breaking-change.sh:35-37`: `sed -i '0,/re/s//…/'` fails with BSD sed (macOS). The same
  subproject supports Darwin explicitly (`install-pact-plugin.sh:27`), and 21's lib.sh targets macOS Docker Desktop.
  Scenario: macOS reader → `breaking-change.sh all` → sed error inside `bump`, and the scenario is reported as failed.
  Fix: `sed -i.bak` with a portable address, or a small python3 replacement.

**M5. 21 lib.sh exposes the OpenBao port-forward on all interfaces when the bridge gateway is not found (Linux)**
- `21-supply-chain-secrets/scripts/lib.sh:60-64`: if `docker network inspect bridge` gives no IPv4 gateway (rootless
  Docker, a custom default bridge), `address=0.0.0.0`. The comment says the intent is "not on every interface".
  Unauthenticated endpoints (`sys/seal-status`, the login endpoint) become reachable from the LAN while a script
  runs. Fix: fail with a hint, or fall back to `127.0.0.1` only and tell the user the tool containers may not reach it.

**M6. 15 e2e.sh header describes 14**
- `15-cdc-debezium/scripts/e2e.sh:2`: "# 14 end to end in Docker Compose …" was copied from 14. The script quoted
  in the textbook would name the wrong subproject. Fix: change it to "15".

**M7. 15 e2e.sh: one failure exits without `fail`, so no logs**
- `15-cdc-debezium/scripts/e2e.sh:79-80`: `flush=$(compose exec … grep … | cut | tr)`. If grep finds no
  `offset.flush.interval.ms` line (a different Debezium image layout), `pipefail` + `set -e` end the script silently
  (no ERR trap in this script, no `fail`). Fix: add `|| fail "cannot read Connect's offset.flush.interval.ms"`.

## Phase A candidates

| Candidate | Verdict | Why |
|---|---|---|
| 03-containers-ci/scripts/compare-images.sh:42 waits | **confirmed** (M1) | readiness timeout gives no failure; garbage row |
| 09-events-kafka/scripts/e2e.sh:58 waits | **confirmed** (M1, minor) | `wait_ready` never fails; later assertion fails with a misleading cause |
| 14-contracts-grpc/compose.yaml:49 waits | rejected | if Apicurio never answers, register-schemas.sh gets HTTP 000 and exits 1; dependants need `service_completed_successfully` |
| 15-cdc-debezium/compose.yaml:49 waits | rejected | same as 14 |
| 16-cqrs-event-sourcing/compose.yaml:49 waits | rejected | same as 14 |
| 15-cdc-debezium/k8s/app/registry.yaml:73 waits | rejected | same script fails, Job retries (`backoffLimit: 10`, `OnFailure`) |
| 16-cqrs-event-sourcing/k8s/app/registry.yaml:73 waits | rejected | same as 15 |
| 17-workflow-orchestration/scripts/drills.sh:1 no set -e | rejected | `set -Eeuo pipefail` at line 14 (after the header comment) |
| 17-workflow-orchestration/scripts/drills.sh:282 waits | rejected | checked at line 287 (`not_staged 6 ...`) |
| 17-workflow-orchestration/scripts/e2e.sh:1 | rejected | `set -Eeuo pipefail` at line 10 |
| 18-fast-startup/scripts/bench.sh:1 | rejected | `set -Eeuo pipefail` at line 9 |
| 18-fast-startup/scripts/bench.sh:62 waits | rejected | `for run in $(seq 1 "$RUNS")`, not a wait |
| 18-fast-startup/scripts/bench.sh:70 waits | rejected | `[ -z "$ready" ]` handled at line 78 (records the failure) |
| 18-fast-startup/scripts/build-images.sh:1 | rejected | `set -Eeuo pipefail` at line 11 |
| 18-fast-startup/scripts/build-images.sh:53 waits | **confirmed** (M1) | training proceeds without readiness; k6 has no thresholds |
| 18-fast-startup/scripts/e2e.sh:1 | rejected | line 7; its wait (88) is checked at 93 |
| 18-fast-startup/scripts/gc.sh:1 | rejected | line 6 (but see M2: `-e` is off inside `$(recorded …)`) |
| 18-fast-startup/scripts/jfr.sh:1 | rejected | line 5 |
| 18-fast-startup/scripts/memory-probe.sh:1 | rejected | line 7 |
| 18-fast-startup/scripts/memory-probe.sh:21 waits | **confirmed** (M1) | no check after the loop |
| 18-fast-startup/scripts/recorded.sh:1 | rejected | a sourced library; every caller (gc.sh, jfr.sh) sets `-Eeuo pipefail` |
| 18-fast-startup/scripts/recorded.sh:4 waits | rejected | comment line |
| 18-fast-startup/scripts/recorded.sh:24 waits | **confirmed** (M1, minor) | slow start goes unnoticed; a dead container is detected at 38 |
| 18-fast-startup/scripts/scale-drill.sh:1 | rejected | line 7 |
| 19-service-mesh/scripts/deploy-local.sh:33 waits | rejected | comment line |
| 19-service-mesh/scripts/deploy-local.sh:34 waits | **confirmed** (M1) | gives up silently after 180 s |
| 19-service-mesh/scripts/drill.sh:1 | rejected | line 16 |
| 19-service-mesh/scripts/e2e.sh:1 | rejected | line 6 |
| 20-progressive-delivery/scripts/drill.sh:1 | rejected | line 14 |
| 20-progressive-delivery/scripts/drill.sh:10, :11 waits | rejected | header comment lines ("until resolved") |
| 20-progressive-delivery/scripts/e2e.sh:1 | rejected | line 12 |
| 21-supply-chain-secrets/scripts/drill.sh:1 | rejected | line 13 |
| 21-supply-chain-secrets/scripts/e2e.sh:1 | rejected | line 19 |
| 21-supply-chain-secrets/scripts/gate-declarative.sh:1 | rejected | line 12 |

The scanner's "no set -e near the top" rule only looked at the first few lines. Every flagged script sets errexit
after its header comment. The only scripts without `-e` are sourced libraries (`*/lib.sh`, `recorded.sh`) and fixtures
or report scripts that count failures on purpose (`set -uo pipefail`: 12/13 `test/*-fixture.sh`,
`22/report.sh`, `22/test/sonar-fixture.sh`). I checked their exit aggregation, and it is correct.

## Declined to judge

- **I5 frequency**: whether the Tempo trace of an orchestration saga in 11 exceeds the pipe buffer needs a real run
  (`curl -s $TEMPO/api/traces/<id> | wc -c`). The mechanism is certain; how often it fires is not.
- **I3 / I1 compose behaviour**: that `docker compose up` starts an exited one-shot container again is standard
  Compose v2 behaviour (and 15's comment relies on it). It was not executed here.
- **platform/registry.sh:22-26**: writing `certs.d/kind-registry:5000/hosts.toml` only works if the node's containerd
  has `config_path = "/etc/containerd/certs.d"`. `platform/kind/cluster.yaml` has no `containerdConfigPatches`. Recent
  kind node images set it by default, and the 21 plan records a successful pull gate. Needs a fresh cluster to confirm
  for the pinned kind version.
- **18 scale-drill.sh:40-43 / 19-20 drill k6 summaries**: they parse `SUMMARY` JSON from `load.js`'s `handleSummary`
  (`values.passes`, `values["p(99)"]`). The format depends on k6 2.4.0. Not checkable without running k6.
- **12 test/reconcile-fixture.sh**: "8000 orders within 15 s" is a timing assertion. It could flake on a slow
  Windows/Git Bash runner. Not measured.
- **Numerical gates in 08 (exactly 36 supplier calls), 19 (≥115 attempts, <10 failures at 30 % faults)**: the
  arithmetic is sound (19: mean 139 attempts, sd ≈ 6.5; P(failed ≥ 10) negligible). Whether the services behave
  exactly as assumed is B1–B4's area.

## Coverage

- **Read fully**: platform/ (bootstrap, registry, down); 03 compare-images, build-images; 04 all; 05 smoke;
  06, 07, 08, 09, 10, 11 e2e; 12 lib, peak, reconcile (fixtures sampled at the end); 13 all five scripts; 14 all
  except the selftest details; 15 deploy-local, e2e, live, reconcile, register-connector, drills,
  register-schemas (+ diff of all four copies); 16 e2e, drills; 17 drills, e2e; 18 lib, bench, build-images, gc, jfr,
  memory-probe, recorded, scale-drill, e2e, bench_report.py; 19 lib, deploy-local, e2e, faults, route, drill
  (compose-e2e head); 20 lib, drill, e2e, deploy-local, gen-slo, inner-loop, skaffold-build; 21 lib, deploy-local,
  supply, gate, gate-declarative, openbao-pubkey, overlay, test/no-secrets-in-output + fixture, policy-test, e2e lines
  1-80; 22 gate, report, sonar, versions, report.py, sonar_gate.py, test/pom-check, test/sonar-fixture,
  test/report-fixture.
- **Sampled or grep only**: 16 live/reconcile/fixtures, 17 live/reconcile/deploy-local, 15/16 test/*.py,
  18 jfr_summary.py/scale_report.py and fixtures, 19/20/21 drill_report.py and fixtures, 21 drill.sh, e2e.sh after
  line 80, test/lib-test.sh, test/stub-server.py, manifests-check.sh, platform-render-check.sh, 22
  cache_plugins_check.py / pom_modules_check.py, 12 test/drain-node-fixture.sh.
- Repo-wide greps: `set -` placement in every *.sh; producer `| grep -q`/`| head` under pipefail; `set -x`, secret
  echo, `cat "$PRIV…"` (no secret reaches stdout or stderr in 21/22; 07 uses the documented local-only realm values).
