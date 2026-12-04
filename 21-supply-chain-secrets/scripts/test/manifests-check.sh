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
want = {"Namespace": 1, "Deployment": 3, "Service": 3, "Cluster": 2, "Job": 2, "NetworkPolicy": 6, "ServiceAccount": 2,
        "SecretStore": 2, "ExternalSecret": 2, "KeycloakRealmImport": 1, "ClusterIssuer": 2, "Certificate": 2,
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
        if local:
            assert image.startswith("kind-registry:5000/hephaestus/supply-") and "@sha256:" in image, f"{target}: {image}"
        else:
            assert image.startswith("ghcr.io/cucumber405d/hephaestus/supply-"), f"{target}: {image}"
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
leaf = next(d for d in docs if d["kind"] == "Certificate" and d["metadata"]["name"] == "secure-shop-21")["spec"]
assert leaf["issuerRef"]["name"] == "hephaestus-21-ca" and leaf["dnsNames"] == ["secure-shop-21.localtest.me"], leaf
print(f"{target}: OK {dict(sorted(kinds.items()))}")
PY
)
for dir in k8s target/overlay-local; do
    kubectl kustomize "$dir" | tr -d '\r' | python3 -c "$CHECK" "$dir"
done
echo "manifests check OK"
