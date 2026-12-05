# 21 — Declarative OpenBao and 21 in profile full — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** OpenBao configures and unseals itself from Git (static seal, self-initialization), 21's secrets are seeded by External Secrets generators, scripts reach OpenBao only through Kubernetes auth roles, and 21 runs in profile `full` with no manual step.

**Architecture:** The platform component `openbao` gets a `seal "static"` stanza (key file from Secret `openbao-seal`, created once by an ESO `Password` generator in a new component `openbao-seal`) and `initialize` stanzas (mounts, Transit key, Kubernetes auth, five policies and roles). 21's manifests add the ServiceAccounts, a write SecretStore and six `PushSecret`s (`IfNotExists`). `lib.sh` logs in with `kubectl create token` → `auth/kubernetes/login`; `openbao-init.sh` and Secret `openbao-init` disappear. PR 1 = all of this (profile supply-chain, CI); PR 2 = tag + flag for `full`.

**Tech Stack:** OpenBao 2.7.3 (chart 0.30.8), External Secrets 2.15.0 (`generators.external-secrets.io/v1alpha1` Password, `external-secrets.io/v1alpha1` PushSecret, `external-secrets.io/v1` ExternalSecret), Argo CD, Kyverno 1.20, bash/python test stand-ins.

**Spec:** `21-supply-chain-secrets/docs/superpowers/specs/2026-12-04-21-declarative-openbao-design.md`

## Global Constraints

- Versions unchanged: OpenBao chart 0.30.8 (OpenBao 2.7.3), External Secrets 2.15.0, Kyverno chart 3.10.0. No platform upgrade without Dmitry.
- No secret in Git, logs or CI output; no root token anywhere after init (self-init revokes it).
- Seal key: 32 bytes, Secret `openbao/openbao-seal`, key `key`, generated once (`refreshPolicy: CreatedOnce`), Argo annotations `argocd.argoproj.io/sync-options: Prune=false,Delete=false` on the ExternalSecret, the generator and the Secret template.
- Lost seal key = loud failure (OpenBao sealed, Degraded) + recipe in `docs/start.md`; no self-healing.
- PushSecret: `updatePolicy: IfNotExists`, `deletionPolicy: None` (deleting 21 never deletes secrets in OpenBao).
- Roles exactly as the spec table: `openbao-reader-21`, `openbao-reader-21-keycloak`, `openbao-seeder-21`, `openbao-operator-21`, `cosign-21`.
- Code, comments, scripts in English; `docs/` in Russian; impact file per commit; Dmitry runs every cluster command (state the duration).

## Review Focus

1. Argo re-sync or recreating Application 21 → the seal Secret and the seeded secrets keep their values (no new key, no overwrite of a rotated secret). Test: Task 5 e2e step 8 "re-sync keeps secrets".
2. OpenBao pod restart → unsealed by itself, ExternalSecrets Ready again. Test: Task 5 e2e step 7 "OpenBao restart".
3. Realm import before `realm-21-secrets` is synced → the operator imports a realm with unresolved placeholders once and never again. Test: Task 3 manifests-check (waves: PushSecret < ExternalSecret < KeycloakRealmImport) + e2e alice login.
4. A script run before the ServiceAccounts exist (fresh cluster, `deploy-local.sh`) → clear message, not a 403 trace. Test: Task 4 lib-test "login without ServiceAccount".
5. Laptop with the old Shamir OpenBao → OpenBao stays sealed with the static config; the migration recipe must name exactly what to delete. Test: Task 6 grep/doc check + Dmitry's one-time migration run (Task 2 Step 3).

---

### Task 1: Gate — static seal, self-init, PushSecret IfNotExists per property on the stand's versions

**Files:**
- Create: `21-supply-chain-secrets/scripts/gate-declarative.sh`, `21-supply-chain-secrets/scripts/gate-declarative/` (namespace `bao-gate`: OpenBao 2.7.3 StatefulSet-less Pod + config ConfigMap, seal key via a Password generator ExternalSecret with `CreatedOnce`, a SecretStore with Kubernetes auth role `gate`, two PushSecrets to `secret/gate/pair` properties `a` and `b`)

**Interfaces:**
- Produces: the verified HCL shape of `seal "static"` + `initialize` and the PushSecret/policy shape used by Tasks 2 and 3; the KV layout decision (properties in one path, or one path per value — spec fallback).

- [ ] **Step 1: Write the gate script** — checks, each printing `ok`/`FAIL`: (a) the seal Secret holds 32 bytes; (b) `sys/seal-status` → `initialized: true, sealed: false` without any init call; (c) `kubectl delete pod` → unsealed again after restart; (d) both PushSecrets Ready and `secret/gate/pair` has `a` and `b` (hash compare only, values never printed); (e) after writing a new `a` by the operator role and annotating both PushSecrets `force-sync`, `a` is unchanged and `b` unchanged; (f) the seal ExternalSecret re-synced (`force-sync`) keeps the Secret's hash. Ends `GATE OK`; cleans up namespace `bao-gate`.
- [ ] **Step 2: Dmitry runs it** (profile supply-chain cluster; ~5 min). Expected: `GATE OK`. If (d)/(e) fail per property: Ruling — KV layout "one path, one value" for Tasks 3–6. If (b)/(c) fail: stop and ask (spec: that part falls back to an Argo Job).
- [ ] **Step 3: Commit** the gate script and its manifests (ledger the result and the layout ruling).

### Task 2: Platform — OpenBao self-initialising with static seal; component `openbao-seal`

**Files:**
- Modify: `platform/apps/templates/openbao.yaml` (server config HCL: listener, raft storage, `seal "static"` with `current_key_id = "openbao-seal-1"`, `current_key = "file:///openbao/seal/key"`, `initialize` stanzas; volume from Secret `openbao-seal`), readiness probe stays sealed-tolerant
- Create: `platform/components/openbao-seal/{kustomization.yaml,seal.yaml}` (Password generator length 32, no symbols; ExternalSecret `openbao-seal`, `refreshPolicy: CreatedOnce`, target Secret `openbao-seal` key `key`, Prune=false/Delete=false). Waves: `external-secrets` stays `-2` (its CRDs first), `openbao-seal` and `openbao` both `-1` (the OpenBao pod waits for the Secret volume)
- Modify: `platform/apps/templates/openbao.yaml` to include the component app (`platform.componentApp`, namespace `openbao`)
- Modify: `.github/workflows/21-supply-chain-secrets.yml` render check
- Test: CI step "The platform renders" (helm template)

**Interfaces:**
- Produces: OpenBao roles/policies (spec table) with these exact paths:
  `openbao-reader-21` → read `secret/data/hephaestus-21/oauth2`; `openbao-reader-21-keycloak` → read `…/oauth2`, `…/users`; `openbao-seeder-21` → create/update/read `secret/data/hephaestus-21/*`, read `secret/metadata/hephaestus-21/*` (exact set from Task 1); `openbao-operator-21` → create/update/read `secret/data/hephaestus-21/*`, read `transit/keys/cosign-21`; `cosign-21` → as today (read key, sign, verify). Bound SA/namespace exactly as the spec table; token TTL 1h (readers, seeder), 30m (operator, cosign).

- [ ] **Step 1: Failing render test** — in the CI render step, for profiles `full` and `supply-chain`: the openbao Application contains `seal "static"`, `initialize`, all five role names, and an Application `openbao-seal`; for `minimal` none of it. Run in CI (no helm in the agent's environment): Expected FAIL before Step 2.
- [ ] **Step 2: Implement** the template and component as above (HCL from Task 1's gate).
- [ ] **Step 3: Verify** — CI render step green; Dmitry: reset OpenBao on the laptop (`kubectl -n openbao delete pvc data-openbao-0 --wait=false; kubectl -n openbao delete pod openbao-0 secret openbao-init`), push, Argo sync (~5 min): `openbao` and `openbao-seal` Healthy, seal-status `sealed: false` with no script run.
- [ ] **Step 4: Commit.**

### Task 3: 21 manifests — identities, write store, seeding, waves

**Files:**
- Create: `21-supply-chain-secrets/k8s/secrets/accounts.yaml` (SAs `openbao-seeder`, `openbao-operator`, `cosign-signer` in `hephaestus-21`, wave `-1`), `21-supply-chain-secrets/k8s/secrets/seed.yaml` (SecretStore `openbao-21-seeder` with role `openbao-seeder-21`, Password generator `secret-21` length 24 no symbols, six PushSecrets `seed-oauth2-{ordering,shop-gateway,inventory}`, `seed-users-{alice,bob,admin}` → `hephaestus-21/oauth2` / `hephaestus-21/users` property = name, `IfNotExists`, `deletionPolicy: None`, `refreshInterval: 1h`, wave `-1`)
- Modify: `21-supply-chain-secrets/k8s/secrets/kustomization.yaml`; realm import wave `1` stays after ExternalSecret `0`
- Test: `21-supply-chain-secrets/scripts/test/manifests-check.sh`

**Interfaces:**
- Consumes: Task 2 role names; Task 1 KV layout.
- Produces: SA names used by Task 4 (`openbao-operator`, `cosign-signer`).

- [ ] **Step 1: Failing test** — manifests-check asserts: kinds `PushSecret: 6`, `Password: 1`, `ServiceAccount: 5`; every PushSecret `updatePolicy == "IfNotExists"`, `deletionPolicy == "None"`, store `openbao-21-seeder`; the set of (remoteKey, property) equals the six pairs; waves: PushSecret < every ExternalSecret < KeycloakRealmImport; no `Secret` kind. Run: `scripts/test/manifests-check.sh` → FAIL on counts.
- [ ] **Step 2: Implement** the manifests. **Step 3:** manifests-check OK. **Step 4: Commit.**

### Task 4: Scripts reach OpenBao through Kubernetes auth only

**Files:**
- Modify: `21-supply-chain-secrets/scripts/lib.sh`, `supply.sh`, `drill.sh`, `gate.sh`, `deploy-local.sh`; Delete (move to `.superpowers/_to_delete/`): `scripts/openbao-init.sh`; Create: `scripts/openbao-pubkey.sh`
- Test: `scripts/test/lib-test.sh`, `scripts/test/lib/{stub-server.py,kubectl}`

**Interfaces:**
- Produces in `lib.sh`:
  - `bao_login <role> <serviceaccount>` → writes `$PRIV/token-<role>`; fails with `ServiceAccount hephaestus-21/<sa> missing: apply 21's manifests (scripts/deploy-local.sh)` when `kubectl create token` fails; uses `auth/kubernetes/login` (`{"role":…,"jwt":…}`), jwt never printed.
  - `bao_api <method> <path> [token-file]` default token file `$PRIV/token-openbao-operator-21` (logs in on first use).
  - `bao_unsealed` unchanged message, with the fix "OpenBao sealed: is Secret openbao/openbao-seal intact? (docs/start.md, 'Ключ печати')".
  - `secret_values` = Secret `openbao/openbao-seal` value + KV values of `oauth2`/`users` (operator role) + Keycloak admin password.
  - `cosign_token` = `bao_login cosign-21 cosign-signer`, then `cosign.env` as today; revoked on exit as today.
  - Removed: `bao_load_init`, `bao_secrets`, every reference to `openbao-init`.
- `openbao-pubkey.sh`: reads `transit/keys/cosign-21` (operator role) → `target/cosign-21.pub` + ConfigMap `kyverno/cosign-21-pub`; prints no secret.
- `deploy-local.sh` order: registry → wait OpenBao Ready and unsealed → apply `k8s/app/namespace.yaml` + `k8s/secrets/accounts.yaml` → `openbao-pubkey.sh` → supply ×3 → overlay → apply → force-sync ExternalSecrets → waits as today (+ PushSecrets Ready before ExternalSecrets).

- [ ] **Step 1: Failing tests in lib-test.sh** (stand-in: `kubectl create token <sa>` prints `jwt-of-<sa>`, or exits 1 when `KUBECTL_MODE=no-sa`; stub-server `POST /v1/auth/kubernetes/login` → `{"auth":{"client_token":"s.<role>-token"}}` and logs the role): `login: role and SA` (token file holds `s.openbao-operator-21-token`, the request named role `openbao-operator-21`); `login without ServiceAccount` (message names `deploy-local.sh`, no trace); `secret_values` contains the seal key, KV values, Keycloak password and no `root`; `cosign_token` logs in as `cosign-21`; `openbao-pubkey.sh` writes the key file and calls `kubectl ... configmap cosign-21-pub`. Remove the openbao-init tests (9, 10). Run → FAIL (functions missing).
- [ ] **Step 2: Implement.** **Step 3:** lib-test, no-secrets-fixture, drill-fixture green. **Step 4: Commit.**

### Task 5: CI and e2e on the declarative OpenBao

**Files:**
- Modify: `21-supply-chain-secrets/scripts/e2e.sh`, `.github/workflows/21-supply-chain-secrets.yml` (no `openbao-init`; wait for `openbao-seal` Healthy)

- [ ] **Step 1: e2e steps (tests first)** — step 1 adds: no Secret `openbao/openbao-init`; OpenBao `initialized`/unsealed. New step 7 "OpenBao restart": record hashes of `oauth2-clients`; `kubectl -n openbao delete pod openbao-0`; within 180 s seal-status unsealed and both ExternalSecrets Ready; hashes equal. New step 8 "re-sync keeps secrets": write a new `ordering` value with the operator role, annotate all PushSecrets and the seal ExternalSecret `force-sync`, wait 30 s: OpenBao still holds the new value (hash), Secret `openbao-seal` hash unchanged; then restore through the rotation path (Keycloak + OpenBao, as drill 2) so later steps work — or run step 8 last.
- [ ] **Step 2: Dmitry runs** reset (Task 2 Step 3) → `deploy-local.sh` → `e2e.sh` → `drill.sh 2` → leak check (~20 min). Expected `E2E OK`, drill 0 failed, leaks 0. **Step 3: Commit; push PR 1; CI green.**

### Task 6: Docs (PR 1)

**Files:** `21-supply-chain-secrets/{README.md,docs/start.md,docs/architecture.md,docs/learning-notes.md}`, `docs/adr/0030-secrets-openbao-external-secrets.md` (section "Декларативный OpenBao"), `docs/textbook/questions.md` (Q: why self-init runs once; what a lost seal key means; why no root token), `docs/start.md` recipes: one-time migration from Shamir; lost seal key (exact commands: delete PVC `data-openbao-0`, pod, ExternalSecret/Secret `openbao-seal` only if lost, then Argo sync).

- [ ] **Step 1:** grep check: no `openbao-init` left outside `docs/superpowers/` and history (`grep -rn openbao-init --exclude-dir=superpowers` → empty). **Step 2:** write docs. **Step 3: Commit.**

### Task 7: PR 2 — 21 in profile full

**Files:** `21-supply-chain-secrets/k8s/kustomization.yaml` (`newTag: sha-<7>` of a main commit whose `publish` job succeeded), `platform/apps/values-full.yaml` (`supplyChainSecrets: true`), `platform/apps/templates/supply-chain-secrets.yaml` comment, docs (README badge/table, `docs/start.md` profile full).

- [ ] **Step 1:** Dmitry confirms the three GHCR packages are public; `docker pull` of each `sha-<7>` without login (~1 min).
- [ ] **Step 2:** manifests-check: in `k8s` (not the overlay) images are `ghcr.io/cucumber405d/hephaestus/supply-*:sha-[0-9a-f]{7}` (test first: fails on `unpublished`).
- [ ] **Step 3:** Dmitry: `bootstrap.sh full` from a new kind cluster (~30–40 min): all Applications Synced/Healthy incl. `supply-chain-secrets`; HTTP 200 on `secure-shop-21.localtest.me`; restart Docker Desktop → Healthy again without commands.
- [ ] **Step 4: Commit, PR 2.**
