#!/usr/bin/env bash
# Profile "backup" of the platform renders the Barman Cloud Plugin the way it can work: in the namespace of the
# CloudNativePG operator, in a later wave than the operator and cert-manager (its certificates), from a pinned chart;
# the profile has nothing heavy, the other light profiles have no plugin, and bootstrap.sh names the profile.
#   29-backup-dr/scripts/test/platform-render-check.sh        (needs helm and python3 with PyYAML; no cluster)
set -euo pipefail
cd "$(dirname "$0")/../../.."   # repository root
[ -f platform/apps/values-backup.yaml ] || { echo "FAIL  no profile backup (platform/apps/values-backup.yaml)" >&2; exit 1; }
out=$(mktemp -d); trap 'rm -rf "$out"' EXIT
if command -v cygpath >/dev/null 2>&1; then out=$(cygpath -m "$out"); fi
for profile in minimal supply-chain backup; do
    helm template platform platform/apps -f "platform/apps/values-$profile.yaml" > "$out/$profile.yaml"
done
python3 - "$out" <<'PY'
import re, sys, yaml
out = sys.argv[1]
def apps(profile):
    docs = yaml.safe_load_all(open(f"{out}/{profile}.yaml", encoding="utf-8"))
    return {d["metadata"]["name"]: d for d in docs if d and d.get("kind") == "Application"}
def check(condition, message):
    if not condition:
        sys.exit(f"FAIL  {message}")
wave = lambda app: int(app["metadata"]["annotations"]["argocd.argoproj.io/sync-wave"])

a = apps("backup")
for name in ("argocd", "cnpg", "cert-manager", "barman-cloud"):
    check(name in a, f"backup: no Application {name}")
plugin = a["barman-cloud"]
for name in ("cnpg", "cert-manager"):
    check(wave(plugin) > wave(a[name]), f"barman-cloud is not in a later wave than {name}")
check(plugin["spec"]["destination"]["namespace"] == a["cnpg"]["spec"]["destination"]["namespace"],
      "the plugin must run in the namespace of the CloudNativePG operator")
source = plugin["spec"]["source"]
check(source["chart"] == "plugin-barman-cloud", f"chart {source['chart']}")
check(re.fullmatch(r"\d+\.\d+\.\d+", source["targetRevision"]), f"chart version is not pinned: {source['targetRevision']}")
check("backup-dr" in a, "backup: no Application backup-dr")
app = a["backup-dr"]
check(wave(app) > wave(plugin), "backup-dr is not in a later wave than the plugin")
check(app["spec"]["source"]["path"] == "29-backup-dr/k8s/app", f"backup-dr: path {app['spec']['source']['path']}")
check(app["spec"]["destination"]["namespace"] == "hephaestus-29", "backup-dr: wrong namespace")
heavy = {"observability", "strimzi", "kafka", "keycloak-operator", "keycloak", "redis", "monitoring"} & set(a)
heavy |= {n for n in a if n.startswith("istio")}
check(not heavy, f"backup: heavy components {sorted(heavy)}")
for profile in ("minimal", "supply-chain"):
    check(not {"barman-cloud", "backup-dr"} & set(apps(profile)), f"{profile}: has components of 29")
lines = [l for l in open("platform/bootstrap.sh", encoding="utf-8") if "minimal" in l and "backstage" in l]
check(len(lines) == 2 and all("backup" in l for l in lines), "bootstrap.sh does not name the profile backup")
print("ok platform profile backup: " + ", ".join(sorted(a)))
PY
