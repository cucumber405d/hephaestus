# 21-supply-chain-secrets Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 07's services in `hephaestus-21` admitted by Kyverno only as our signed images with SBOM and Trivy attestations (key in OpenBao Transit; keyless on main), OAuth2 secrets from OpenBao via External Secrets (also into the realm import), TLS from cert-manager — proven by e2e and drills.

**Architecture:** No service code: 07's modules are built by Jib into a local registry beside kind. Tools run as containers (cosign, trivy, kyverno CLI, bao CLI) so Dmitry installs nothing. Platform gains cert-manager, External Secrets, OpenBao (chart only; init by script), Kyverno (+ Audit policies), profile `supply-chain`, a registry script and an HTTPS listener. 21's kustomize: `app` (07's manifests with `supply-*` images, realm `hephaestus-21`), `secrets` (SecretStores, ExternalSecrets), `tls` (issuers, certificate, ReferenceGrant, routes), `policy` (Enforce policies of the namespace).

**Tech Stack:** Kyverno (chart 3.x), cert-manager, External Secrets Operator, OpenBao (chart, Raft), Cosign v2/v3 (container), Trivy (container, `--format cosign-vuln`), CycloneDX (Trivy `--format cyclonedx`), registry:2, Keycloak operator RealmImport placeholders, kind + Argo CD.

**Spec:** `21-supply-chain-secrets/docs/superpowers/specs/2026-12-03-21-supply-chain-secrets-design.md`

## Global Constraints

- Namespace `hephaestus-21`; realm `hephaestus-21`; host `secure-shop-21.localtest.me` (HTTP and HTTPS); images `hephaestus/supply-{gateway,ordering,inventory}` built from `07-security` modules (no change to 07's code or manifests).
- Image reference in manifests: `kind-registry:5000/hephaestus/supply-<m>@sha256:…` (pinned by digest, written by `deploy-local.sh` into the local overlay); pushes from the host go to `localhost:5001` (same registry, same repository).
- Signing key: OpenBao Transit key `cosign-21`, cosign `--key hashivault://cosign-21`; public key published as Secret `cosign-21-pub` (key `cosign.pub`) in namespace `kyverno`.
- Attestations: CycloneDX SBOM (`--type cyclonedx`) and Trivy vulnerability report (`--type vuln`, Trivy `--ignore-unfixed`); good images' Jib base image pinned by digest.
- Enforce only in `hephaestus-21` (`failurePolicy: Fail`, namespaceSelector); Audit elsewhere with the exclusions of spec decision 6 (`failurePolicy: Ignore`).
- Secrets: OpenBao KV v2 `secret/hephaestus-21/oauth2` (keys `ordering`, `shop-gateway`, `inventory`); ESO via Kubernetes auth role `external-secrets-21`; no secret value in Git, logs or CI output; root token and unseal key only in Secret `openbao/openbao-init`.
- Platform flags: `certManager`, `externalSecrets`, `openbao`, `kyverno`, `supplyChainSecrets` (false in values.yaml; first four true in `full` and in new profile `supply-chain` = argocd, gateway, cnpg, keycloak, certManager, externalSecrets, openbao, kyverno).
- English in code/scripts/YAML; docs Russian; impact file per commit; Dmitry runs everything that needs Maven, Docker, kind or the network.

## Review Focus

1. A policy that passes what it should block (Audit instead of Enforce, match by tag, wrong image pattern so our images skip verification) → every "rejected" drill asserts the API server's denial message (Task 4 fixture, Task 5 e2e).
2. Registry name that resolves for one consumer only (containerd vs Kyverno vs host) → e2e gate step 1 (Task 5).
3. Secret values leaking into script output or CI logs (bao, kubectl get secret -o yaml, set -x) → a grep check of every script output in e2e (Task 5).
4. Sealed OpenBao after a restart silently breaking ESO refresh → `openbao-init.sh` idempotent + e2e asserts ExternalSecret `Ready` (Task 2, Task 5).
5. Rotation that updates only one side (OpenBao or Keycloak) → rotation drill measures both windows and ends with a successful token (Task 6).

---

### Task 1: Platform — components, profile, registry, HTTPS listener

**Files:** `platform/apps/templates/{cert-manager,external-secrets,openbao,kyverno,supply-chain-secrets}.yaml`, `platform/components/kyverno-audit/*` (ClusterPolicies Audit: `verify-hephaestus-images` matching images `*/hephaestus/supply-*`, `allowed-registries`), `platform/apps/values.yaml` (versions + flags), `values-full.yaml`, new `values-supply-chain.yaml`, `platform/bootstrap.sh` (profile list), `platform/registry.sh` (idempotent: container `kind-registry` registry:2 on network `kind`, host port 5001; `/etc/containerd/certs.d/kind-registry:5000/hosts.toml` on every node; ConfigMap `local-registry-hosting` in kube-public), `platform/kind/cluster.yaml` (extraPortMappings 30443→443), `platform/components/gateway/gateway.yaml` (listener `https-supply`, port 443, hostname `secure-shop-21.localtest.me`, TLS terminate, certificateRef `hephaestus-21/secure-shop-21-tls`) + EnvoyProxy NodePort 30443 for 443.

- [ ] **Step 1 (Dmitry):** `helm search repo` for the four charts (pin latest stable); `helm template platform/apps` for every profile: `supply-chain` → the four Applications + keycloak; `minimal`/`mesh`/`delivery` → none; render of other Applications byte-identical to main (as in 20's minors PR). Commit `feat(21): cert-manager, External Secrets, OpenBao, Kyverno on the platform; profile supply-chain`.

### Task 2: OpenBao init and the gates (cosign over Transit, ESO)

**Files:** `21-supply-chain-secrets/scripts/lib.sh` (`k`, `ok`, `fail`, `bao <args>` = `kubectl exec openbao-0 -- bao` with the root token from Secret `openbao-init` via env, never echoed; `tool <image> <args>` = docker run on network `kind` with `--add-host host.docker.internal:host-gateway`), `scripts/openbao-init.sh` (init → Secret `openbao-init`; unseal; KV v2 `secret/`; Transit + key `cosign-21` (ecdsa-p256); Kubernetes auth with roles `external-secrets-21` (policy read `secret/data/hephaestus-21/*`) and policy `cosign-21` (transit sign/verify/read of `cosign-21`); seeds `secret/hephaestus-21/oauth2` with random values only if absent; writes Secret `kyverno/cosign-21-pub` from `transit/keys/cosign-21`), `scripts/test/no-secrets-in-output.sh` (fails when any value from `secret/hephaestus-21/oauth2`, the root token or the unseal key appears in the given files).

**Interfaces:** `bao`, `tool`, `cosign_env` (prints `VAULT_ADDR=http://host.docker.internal:8200` + a short-lived token with policy `cosign-21`, through `kubectl port-forward --address 0.0.0.0 svc/openbao 8200` started by the caller) for Tasks 4–6.

- [ ] **Step 1:** fixture for `no-secrets-in-output.sh` (a file with a planted value → fail; clean → pass) RED → script → GREEN.
- [ ] **Step 2 (Dmitry, gate):** bootstrap `supply-chain`, `platform/registry.sh`, `openbao-init.sh` twice (second run is a no-op), then: push a tiny image to `localhost:5001`, `cosign sign --key hashivault://cosign-21` and `cosign verify --key hashivault://cosign-21` in containers; a pod in a test namespace pulling `kind-registry:5000/...` runs. Gate result goes to the ledger; a failure changes the plan before Task 3. Commit `feat(21): OpenBao init, Transit signing key, Kubernetes auth`.

### Task 3: 21's manifests

**Files:** `21-supply-chain-secrets/k8s/{kustomization.yaml,app/*,secrets/*,tls/*,policy/*}`, `k8s/overlays/local/kustomization.yaml` (images by digest, generated `images.env`), `keycloak` realm import `k8s/keycloak/realm-import.yaml` (namespace `keycloak`, realm `hephaestus-21`, client secrets `${ORDERING_SECRET}` etc. with `spec.placeholders` from Secret `realm-21-secrets`), `scripts/test/manifests-check.sh` (as 20's: kustomize render, counts, no `kind: Secret` with data in Git, every container of our Deployments references `kind-registry:5000/hephaestus/supply-*@sha256:` in the overlay, issuers present).

`app`: 07's gateway/ordering/inventory manifests with issuer/token URIs on realm `hephaestus-21`, redirect host `secure-shop-21.localtest.me`, NetworkPolicies from 07 plus egress to OpenBao none (apps never call OpenBao). `secrets`: SecretStore `openbao` (Kubernetes auth, role `external-secrets-21`), ExternalSecret `oauth2-clients` (refreshInterval 15s) in `hephaestus-21`, ExternalSecret `realm-21-secrets` in `keycloak` with its own SecretStore. `tls`: ClusterIssuer `selfsigned`, Certificate `hephaestus-root-ca` (isCA), ClusterIssuer `hephaestus-ca`, Certificate `secure-shop-21-tls` (duration 1h, renewBefore 50m on the stand), ReferenceGrant for the platform Gateway, HTTPRoutes on listeners http and https-supply. `policy`: ClusterPolicy `supply-21-enforce` (Enforce; verifyImages for `kind-registry:5000/hephaestus/supply-*` with attestor `keys.secret cosign-21-pub`, attestations cyclonedx (exists) and vuln (condition: no CRITICAL), `mutateDigest: true`, `verifyDigest: true`, `allowInsecureRegistry` only via the image pattern of kind-registry; second rule for `ghcr.io/cucumber405d/hephaestus/supply-*` keyless issuer `https://token.actions.githubusercontent.com`, subject `https://github.com/cucumber405d/hephaestus/.github/workflows/*`), ClusterPolicy `supply-21-allowed-registries` (Enforce: other images only from `ghcr.io/cloudnative-pg/*`, `docker.io/curlimages/*`, `docker.io/grafana/k6*`).

- [ ] **Step 1:** `manifests-check.sh` RED (empty dir) → manifests → GREEN (Dmitry runs kubectl kustomize). Commit `feat(21): 07's services on OpenBao secrets, TLS and admission policies`.

### Task 4: Build, scan, attest, sign — and the policies offline

**Files:** `scripts/supply.sh <module> [--vulnerable] [--unsigned] [--foreign-key]` (Jib `-Djib.to.image=localhost:5001/hephaestus/supply-<m>` → digest; Trivy `image --format cyclonedx` → `target/supply/<m>.cdx.json`; Trivy `--format cosign-vuln --ignore-unfixed` → `<m>.vuln.json`; `cosign attest --type cyclonedx|vuln`; `cosign sign`; all with `--key hashivault://cosign-21` unless the flag says otherwise; `--vulnerable` uses the old base image `-Djib.from.image=` pinned in the script; writes `target/supply/images.env` `<m>=kind-registry:5000/hephaestus/supply-<m>@sha256:…`), `k8s/policy/test/*` (kyverno CLI test: resources + `kyverno-test.yaml` with expected pass/fail for: signed+attested, unsigned, foreign registry, CRITICAL vuln predicate — verifyImages cases use `--registry`-free mocked attestations where the CLI supports it, otherwise validate-rule cases only), `scripts/test/policy-test.sh` (`kyverno test` in a container).

- [ ] **Step 1:** `policy-test.sh` RED (no test dir) → tests and policies → GREEN. **Step 2 (Dmitry):** `supply.sh` for the three modules → `cosign verify` + `cosign verify-attestation --type cyclonedx|vuln` pass; Trivy summary in the output. Commit `feat(21): SBOM, Trivy and signatures with the key in OpenBao; policies tested offline`.

### Task 5: Deploy and e2e on kind

**Files:** `scripts/deploy-local.sh` (registry.sh, openbao-init.sh, supply.sh ×3, overlay images from `images.env`, apply realm import secret first, then `kubectl apply -k k8s/overlays/local`, wait ExternalSecrets Ready, Certificate Ready, Deployments), `scripts/e2e.sh`.

e2e, in this order: **gate** — Kyverno admitted our pods and their image fields carry digests (`mutateDigest`); ExternalSecrets `Ready`, Secret `oauth2-clients` owned by ESO, no `kind: Secret` with data under `21-supply-chain-secrets/k8s`; Keycloak issues a client-credentials token to `ordering` with the secret read from OpenBao (through a probe pod, value never printed); API through HTTP and HTTPS (`curl --cacert` with the CA from `hephaestus-root-ca`; from a pod against the Envoy Service, and from the host when port 443 is mapped); admission: `kubectl run` in `hephaestus-21` with (a) unsigned image (`supply.sh --unsigned`), (b) foreign key, (c) `--vulnerable`, (d) `docker.io/library/nginx` — each denied with Kyverno's message naming the policy; the same unsigned image in a scratch namespace admitted and a PolicyReport with `fail` appears; `no-secrets-in-output.sh` over every log of the run.

- [ ] **Step 1 (Dmitry):** `bootstrap.sh supply-chain <rev>` + `deploy-local.sh` + `e2e.sh` → `E2E OK`. Commit `feat(21): deploy to kind and the supply chain e2e`.

### Task 6: Drills

**Files:** `scripts/drill.sh <1..3|all>`, `scripts/drill_report.py` + fixture. 1 admission table (each case: admitted/denied, policy, message, latency of the admission request); 2 rotation — `rotate.sh ordering`: new random value → OpenBao → Keycloak Admin API; measure: time until Secret updated (ESO), until Ordering pods run with it, failed client-credentials calls in between (k6 orders at 5/s through the Gateway with a user token from `shop-cli`), first success; 3 certificate — force renewal (`cmctl renew` equivalent: delete Secret or annotate) and measure time to a new serial served by Envoy.

- [ ] **Step 1:** fixture RED → parser → GREEN; **Step 2 (Dmitry):** `drill.sh all`. Commit `feat(21): drills — admission, rotation, renewal`.

### Task 7: CI and keyless publish

**Files:** `.github/workflows/21-supply-chain-secrets.yml` (checks: exec bits, fixtures, policy-test, manifests-check, platform render; e2e: kind + `bootstrap.sh supply-chain`, wait Applications, `deploy-local.sh`, `e2e.sh`, `no-secrets-in-output.sh` over the job's logs), `.github/workflows/publish-image.yml` (optional input `attest: true` → `permissions: id-token: write`, Trivy SBOM + vuln, `cosign attest` and `cosign sign` keyless on the pushed digest; default false so the other subprojects are unchanged), publish job of 21 (main only, matrix of the three modules).

- [ ] **Step 1 (Dmitry):** PR → green. Commit `ci(21): checks, e2e on kind, keyless signing on publish`.

### Task 8: Numbers, docs, ADRs

**Files:** README, `docs/{start,architecture,learning-notes}.md`, `docs/adr/0029-signed-images-admission.md`, `docs/adr/0030-secrets-openbao-external-secrets.md`, ADR registry, root README badge, textbook questions (SBOM CycloneDX vs SPDX, Trivy, cosign key vs keyless, Rekor/Fulcio, attestations/in-toto, Kyverno vs Gatekeeper vs ValidatingAdmissionPolicy, digest pinning, OpenBao vs Vault, seal/unseal, ESO vs Sealed Secrets vs SOPS, cert-manager issuers, ACME), `15-cdc-debezium/k8s/app/secrets.yaml` comment updated to point to 21.

- [ ] **Step 1:** write from Dmitry's results only (n=1). Commit `docs(21): results, architecture, ADR-0029/0030`.
