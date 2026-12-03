#!/usr/bin/env bash
# Renders 20's kustomizations (Argo CD's and the local overlay) and checks what they contain: workloads, Services,
# routes, analyses, SLO rules, images and pull policies. Needs kubectl and python3 with PyYAML.
set -euo pipefail
cd "$(dirname "$0")/../.."   # 20-progressive-delivery
# The checker reads the rendered manifests on stdin, so its code comes from a variable, not a heredoc
CHECK=$(cat <<'PY'
import sys, yaml, collections
target = sys.argv[1]
# kustomize prints matchType "=" of the AlertmanagerConfig unquoted; PyYAML reads a bare = as the YAML 1.1 value tag
yaml.SafeLoader.add_constructor("tag:yaml.org,2002:value", lambda loader, node: loader.construct_scalar(node))
docs = [d for d in yaml.safe_load_all(sys.stdin) if d]
kinds = collections.Counter(d["kind"] for d in docs)
want = {"Rollout": 2, "Deployment": 2, "Service": 7, "HTTPRoute": 2, "Cluster": 2, "Job": 2, "AnalysisTemplate": 2,
        "PrometheusRule": 1, "AlertmanagerConfig": 1, "PodMonitor": 1, "AuthorizationPolicy": 2, "Gateway": 1}
bad = {k: (kinds.get(k, 0), v) for k, v in want.items() if kinds.get(k, 0) != v}
assert not bad, f"{target}: kind counts (got, want) {bad}"
assert all(d["metadata"].get("namespace") == "hephaestus-20" for d in docs if d["kind"] != "Namespace"), "namespace"
local = target.endswith("local")
for d in docs:
    if d["kind"] in ("Rollout", "Deployment", "Job") and d["metadata"]["name"] != "alert-sink":
        c = d["spec"]["template"]["spec"]["containers"][0]
        repo = "hephaestus/mesh-" if local else "ghcr.io/cucumber405d/hephaestus/mesh-"
        tag = ":jib" if local else ":sha-fed4fcf"
        assert c["image"].startswith(repo) and c["image"].endswith(tag), f"{target}: {d['metadata']['name']} {c['image']}"
        assert (c.get("imagePullPolicy") == "Never") == local, f"{target}: pull policy of {d['metadata']['name']}"
    if d["kind"] == "Deployment" and d["metadata"]["name"] == "alert-sink":
        assert "imagePullPolicy" not in d["spec"]["template"]["spec"]["containers"][0], "alert-sink pulls its image"
inv = next(d for d in docs if d["kind"] == "Rollout" and d["metadata"]["name"] == "inventory")
canary = inv["spec"]["strategy"]["canary"]
assert canary["trafficRouting"]["plugins"]["argoproj-labs/gatewayAPI"]["httpRoute"] == "inventory"
assert [s["setWeight"] for s in canary["steps"] if "setWeight" in s] == [10, 30, 60]
assert sum(1 for s in canary["steps"] if "analysis" in s) == 3
route = next(d for d in docs if d["kind"] == "HTTPRoute" and d["metadata"]["name"] == "inventory")
assert [(b["name"], b["weight"]) for b in route["spec"]["rules"][0]["backendRefs"]] == [("inventory-stable", 100), ("inventory-canary", 0)]
assert "timeouts" not in route["spec"]["rules"][0] and "retry" not in route["spec"]["rules"][0], "no mesh resilience"
bg = next(d for d in docs if d["kind"] == "Rollout" and d["metadata"]["name"] == "ordering")["spec"]["strategy"]["blueGreen"]
assert (bg["activeService"], bg["previewService"]) == ("ordering", "ordering-preview")
print(f"{target}: OK {dict(sorted(kinds.items()))}")
PY
)
for dir in k8s k8s/overlays/local; do
    kubectl kustomize "$dir" | tr -d '\r' | python3 -c "$CHECK" "$dir"
done
echo "manifests check OK"
