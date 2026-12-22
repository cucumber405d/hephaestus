#!/usr/bin/env bash
# Renders 21's manifests (Argo CD's k8s/ and the local overlay generated from a fixture images list) and checks what
# they contain: the workloads, no Secret at all (they come from OpenBao), placeholders instead of secrets in the realm,
# images by digest from the local registry, Enforce only for hephaestus-21, the TLS chain. Needs kubectl and python3
# with PyYAML.
set -euo pipefail
cd "$(dirname "$0")/../.."   # 21-supply-chain-secrets
scripts/overlay.sh scripts/test/manifests/images.txt >/dev/null
CHECK=$(cat <<'PY'
import sys, yaml, collections
yaml.SafeLoader.add_constructor("tag:yaml.org,2002:value", lambda loader, node: loader.construct_scalar(node))
target = sys.argv[1]
text = sys.stdin.read()
docs = [d for d in yaml.safe_load_all(text) if d]
kinds = collections.Counter(d["kind"] for d in docs)
want = {"Namespace": 1, "Deployment": 4, "Service": 4, "Cluster": 2, "Job": 2, "NetworkPolicy": 7, "ServiceAccount": 5,
        "SecretStore": 3, "PushSecret": 6, "Password": 1, "ExternalSecret": 2, "KeycloakRealmImport": 1, "ClusterIssuer": 2, "Certificate": 2,
        "EnvoyProxy": 1, "Gateway": 1, "HTTPRoute": 2, "ImageValidatingPolicy": 2, "ValidatingPolicy": 1, "Secret": 0}
bad = {k: (kinds.get(k, 0), v) for k, v in want.items() if kinds.get(k, 0) != v}
assert not bad, f"{target}: kind counts (got, want) {bad}"
assert "local-only" not in text, f"{target}: a secret value of 07 is in the manifests"
ns = lambda kind, name: next(d for d in docs if d["kind"] == kind and d["metadata"]["name"] == name)["metadata"].get("namespace")
for d in docs:
    if d["kind"] in ("Deployment", "Service", "Cluster", "Job", "NetworkPolicy", "ExternalSecret", "Gateway", "HTTPRoute", "EnvoyProxy") \
            and d["metadata"]["name"] != "realm-21-secrets":
        assert d["metadata"].get("namespace") == "hephaestus-21", f"{target}: {d['kind']} {d['metadata']['name']} namespace"
assert ns("KeycloakRealmImport", "hephaestus-21") == "keycloak", "realm import namespace"
assert ns("ExternalSecret", "realm-21-secrets") == "keycloak", "realm secrets namespace"
assert ns("Certificate", "hephaestus-21-root-ca") == "cert-manager", "root CA namespace (ClusterIssuer reads it there)"
realm = next(d for d in docs if d["kind"] == "KeycloakRealmImport")["spec"]["realm"]
for c in realm["clients"]:
    assert "secret" not in c or c["secret"].startswith("${"), f"client {c['clientId']} has a literal secret"
for u in realm["users"]:
    for cred in u.get("credentials", []):
        assert cred["value"].startswith("${"), f"user {u['username']} has a literal password"
local = target.endswith("overlay-local")
for d in docs:
    if d["kind"] in ("Deployment", "Job"):
        image = d["spec"]["template"]["spec"]["containers"][0]["image"]
        if d["metadata"]["name"] == "redis":
            # The gateway's session store: a public image, admitted by the registry list (allowed-registries.yaml)
            assert image == "redis:8-alpine", f"{target}: redis image {image}"
        elif local:
            assert image.startswith("kind-registry:5000/hephaestus/supply-") and "@sha256:" in image, f"{target}: {image}"
        else:
            # Argo CD (profile full) runs GHCR images published and signed keyless on main: a real tag, not a placeholder
            import re
            assert re.fullmatch(r"ghcr\.io/cucumber405d/hephaestus/supply-(inventory|ordering|gateway):sha-[0-9a-f]{7}", image), \
                f"{target}: {image} is not a published tag (sha-<commit>)"
for d in docs:
    if d["kind"] in ("ImageValidatingPolicy", "ValidatingPolicy"):
        s = d["spec"]
        assert s["validationActions"] == ["Deny"] and s["failurePolicy"] == "Fail", f"{d['metadata']['name']}: not Enforce"
        assert s["matchConstraints"]["namespaceSelector"] == {"matchLabels": {"kubernetes.io/metadata.name": "hephaestus-21"}}, \
            f"{d['metadata']['name']}: Enforce outside hephaestus-21"
        rules = s["matchConstraints"]["resourceRules"]
        assert any("pods/ephemeralcontainers" in r["resources"] for r in rules), \
            f"{d['metadata']['name']}: kubectl debug (pods/ephemeralcontainers) not covered"
        if d["kind"] == "ImageValidatingPolicy":
            assert s["validationConfigurations"] == {"mutateDigest": True, "verifyDigest": True, "required": True}, d["metadata"]["name"]
            all_images = next(v["expression"] for v in s.get("variables", []) if v["name"] == "allImages")
            for kind in ("containers", "initContainers", "ephemeralContainers"):
                assert f"images.{kind}" in all_images, f"{d['metadata']['name']}: {kind} not verified"
            for v in s["validations"]:
                assert "images.containers" not in v["expression"], \
                    f"{d['metadata']['name']}: a validation checks only images.containers"
for d in docs:
    if d["kind"] == "ImageValidatingPolicy":
        name, vals = d["metadata"]["name"], d["spec"]["validations"]
        report = [v for v in vals if "attestations.vuln" in v["expression"] and "CRITICAL" not in v["expression"]]
        critical = [v for v in vals if "CRITICAL" in v["expression"]]
        assert len(report) == 1 and "CRITICAL" not in report[0]["message"], f"{name}: no own check for the Trivy report"
        assert len(critical) == 1 and "has(extractPayload" in critical[0]["expression"].replace(" ", ""), f"{name}: Results read without has()"
keyless = next(d for d in docs if d["metadata"]["name"] == "supply-21-signed-images-keyless")["spec"]
subject = keyless["attestors"][0]["cosign"]["keyless"]["identities"][0]["subjectRegExp"]
assert subject == r"^https://github\.com/cucumber405d/hephaestus/\.github/workflows/21-supply-chain-secrets\.yml@refs/heads/main$", \
    f"keyless: only 21's workflow on main may sign: {subject}"
for d in docs:
    if d["kind"] == "SecretStore":
        key = (d["metadata"]["namespace"], d["metadata"]["name"])
        want = {("hephaestus-21", "openbao-21"): "openbao-reader-21", ("keycloak", "openbao-21"): "openbao-reader-21-keycloak",
                ("hephaestus-21", "openbao-21-seeder"): "openbao-seeder-21"}[key]
        got = d["spec"]["provider"]["vault"]["auth"]["kubernetes"]["role"]
        assert got == want, f"SecretStore {key}: role {got}, want {want}"
# Seeding: generated values pushed into OpenBao only if absent, never deleted from it; before anything reads them
pushes = [d for d in docs if d["kind"] == "PushSecret"]
pairs = set()
for d in pushes:
    sp = d["spec"]
    assert sp["updatePolicy"] == "IfNotExists" and sp["deletionPolicy"] == "None", f"{d['metadata']['name']}: {sp}"
    assert [r["name"] for r in sp["secretStoreRefs"]] == ["openbao-21-seeder"], d["metadata"]["name"]
    assert sp["selector"]["generatorRef"]["kind"] == "Password", d["metadata"]["name"]
    for m in sp["data"]:
        pairs.add((m["match"]["remoteRef"]["remoteKey"], m["match"]["remoteRef"]["property"]))
assert pairs == {("hephaestus-21/oauth2", p) for p in ("ordering", "shop-gateway", "inventory")} | \
    {("hephaestus-21/users", u) for u in ("alice", "bob", "admin")}, f"seeded pairs {sorted(pairs)}"
wave = lambda d: int(d["metadata"].get("annotations", {}).get("argocd.argoproj.io/sync-wave", "0"))
first_read = min(wave(d) for d in docs if d["kind"] == "ExternalSecret")
assert max(wave(d) for d in pushes) < first_read, "PushSecrets must come before the ExternalSecrets"
assert max(wave(d) for d in docs if d["kind"] == "ExternalSecret") < wave(next(d for d in docs if d["kind"] == "KeycloakRealmImport")), \
    "the realm import must come after the ExternalSecrets"
leaf = next(d for d in docs if d["kind"] == "Certificate" and d["metadata"]["name"] == "secure-shop-21")["spec"]
assert leaf["issuerRef"]["name"] == "hephaestus-21-ca" and leaf["dnsNames"] == ["secure-shop-21.localtest.me"], leaf
print(f"{target}: OK {dict(sorted(kinds.items()))}")
PY
)
for dir in k8s target/overlay-local; do
    kubectl kustomize "$dir" | tr -d '\r' | python3 -c "$CHECK" "$dir"
done
echo "manifests check OK"
