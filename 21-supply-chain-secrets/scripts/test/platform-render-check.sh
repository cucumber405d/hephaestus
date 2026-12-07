#!/usr/bin/env bash
# The platform renders with 21's components and a declarative OpenBao: in profiles full and supply-chain the openbao
# Application carries the static seal and the self-initialization (five roles of 21), mounts Secret openbao-seal, and
# the component openbao-seal (Password generator, ExternalSecret created once, never pruned or deleted by Argo CD)
# comes in the same wave; profiles without 21's components have none of it. Needs helm, kubectl and python3 with
# PyYAML.
#   21-supply-chain-secrets/scripts/test/platform-render-check.sh
set -euo pipefail
cd "$(dirname "$0")/../../.."   # repository root
out=$(mktemp -d); trap 'rm -rf "$out"' EXIT
for profile in minimal full mesh delivery supply-chain; do
    helm template platform platform/apps -f "platform/apps/values-$profile.yaml" > "$out/$profile.yaml"
done
kubectl kustomize platform/components/openbao-seal > "$out/seal.yaml" 2>/dev/null || : > "$out/seal.yaml"
python3 - "$out" <<'PY'
import sys, yaml
out = sys.argv[1]
def apps(profile):
    return {d["metadata"]["name"]: d for d in yaml.safe_load_all(open(f"{out}/{profile}.yaml"))
            if d and d.get("kind") == "Application"}
roles = ["openbao-reader-21", "openbao-reader-21-keycloak", "openbao-seeder-21", "openbao-operator-21", "cosign-21"]
for profile in ["minimal", "mesh", "delivery"]:
    a = apps(profile)
    assert "openbao" not in a and "openbao-seal" not in a, f"{profile}: OpenBao without 21's components"
for profile in ["full", "supply-chain"]:
    a = apps(profile)
    assert "openbao-seal" in a, f"{profile}: no Application openbao-seal"
    seal_app = a["openbao-seal"]
    assert seal_app["spec"]["source"]["path"] == "platform/components/openbao-seal", seal_app["spec"]["source"]
    assert seal_app["spec"]["destination"]["namespace"] == "openbao"
    waves = {n: a[n]["metadata"]["annotations"]["argocd.argoproj.io/sync-wave"] for n in ("external-secrets", "openbao-seal", "openbao")}
    assert int(waves["external-secrets"]) < int(waves["openbao-seal"]) == int(waves["openbao"]), f"{profile}: waves {waves}"
    server = a["openbao"]["spec"]["source"]["helm"]["valuesObject"]["server"]
    config = server["ha"]["raft"]["config"]
    for text in ['seal "static"', 'current_key = "file:///openbao/seal/key"', 'initialize ', 'storage "raft"']:
        assert text in config, f"{profile}: OpenBao config without {text!r}"
    for role in roles:
        assert f"auth/kubernetes/role/{role}\"" in config, f"{profile}: no role {role}"
    assert any(v.get("secret", {}).get("secretName") == "openbao-seal" for v in server.get("volumes") or []), f"{profile}: Secret openbao-seal not mounted"
    assert any(m.get("mountPath") == "/openbao/seal" for m in server.get("volumeMounts") or []), f"{profile}: no mount /openbao/seal"
docs = [d for d in yaml.safe_load_all(open(f"{out}/seal.yaml")) if d]
kinds = {d["kind"]: d for d in docs}
assert set(kinds) == {"Password", "ExternalSecret"}, f"openbao-seal: kinds {sorted(kinds)}"
pw, es = kinds["Password"], kinds["ExternalSecret"]
assert pw["spec"]["length"] == 32 and pw["spec"].get("symbols", 0) == 0, pw["spec"]
assert es["spec"]["refreshPolicy"] == "CreatedOnce", es["spec"]
assert es["spec"]["target"]["name"] == "openbao-seal"
for d in docs:
    opts = d["metadata"].get("annotations", {}).get("argocd.argoproj.io/sync-options", "")
    assert "Prune=false" in opts and "Delete=false" in opts, f"{d['kind']}: Argo CD may delete it ({opts!r})"
tmpl = es["spec"]["target"].get("template", {})
assert "Prune=false" in tmpl.get("metadata", {}).get("annotations", {}).get("argocd.argoproj.io/sync-options", ""), "Secret openbao-seal: Argo CD may delete it"
print("platform render check OK")
PY
