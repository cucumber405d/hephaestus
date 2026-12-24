#!/usr/bin/env bash
# Self-test of the SLO as code: the committed PrometheusRule is what Sloth generates from slo/ (and a tampered copy
# is caught), the rules load in promtool, and the page alert has the burn rates of the 1-day windows.
# Needs Docker (Sloth, promtool) and python3 with PyYAML.
set -euo pipefail
cd "$(dirname "$0")/../.."   # 20-progressive-delivery
fail() { echo "FAIL  $*" >&2; exit 1; }
RULES=k8s/observability/prometheusrule-slo.yaml
TMP=$(mktemp -d)
# promtool runs as nobody in its container: 0700 from mktemp would hide the rules on Linux (not on Docker Desktop)
chmod 755 "$TMP"
trap 'rm -rf "$TMP"' EXIT
# Docker Desktop on Windows wants C:/... for bind mounts; pwd -W gives that in Git Bash, plain pwd elsewhere
hostpath() { (cd "$1" && { pwd -W 2>/dev/null || pwd; }); }

scripts/gen-slo.sh --check || fail "committed rules differ from slo/ (run scripts/gen-slo.sh)"
sed 's/(14\.4 \*/(1.44 */' "$RULES" > "$TMP/tampered.yaml"
if RULES_FILE="$TMP/tampered.yaml" scripts/gen-slo.sh --check >/dev/null 2>&1; then fail "tampered rules accepted"; fi

python3 - "$RULES" "$TMP/rules.yaml" <<'PY' || fail "rule content"
import sys, yaml
doc = yaml.safe_load(open(sys.argv[1]))
assert doc["kind"] == "PrometheusRule", doc["kind"]
yaml.safe_dump(doc["spec"], open(sys.argv[2], "w"))
alerts = [r for g in doc["spec"]["groups"] for r in g["rules"] if "alert" in r]
names = {(a["alert"], a["labels"].get("sloth_severity")) for a in alerts}
assert ("InventoryAvailability", "page") in names, names
assert ("InventoryAvailability", "ticket") in names, names
import re
burn = lambda sev: sorted({round(float(x), 2) for a in alerts if a["labels"].get("sloth_severity") == sev
                           for x in re.findall(r"\(([0-9.]+) \* 0\.005\)", a["expr"])})
assert burn("page") == [6.0, 14.4], burn("page")
assert burn("ticket") == [1.0, 3.0], burn("ticket")
PY
MSYS_NO_PATHCONV=1 docker run --rm -v "$(hostpath "$TMP"):/r" --entrypoint promtool prom/prometheus:v3.7.3 check rules /r/rules.yaml \
    || fail "promtool"
# what the rules record: a budget of 1 without any error, no NaN after an idle hour, a page at 30 % errors
cp scripts/test/slo-rules-test.yaml "$TMP/"
MSYS_NO_PATHCONV=1 docker run --rm -v "$(hostpath "$TMP"):/r" --entrypoint promtool prom/prometheus:v3.7.3 test rules /r/slo-rules-test.yaml \
    || fail "the rules record something else"
echo "slo fixture OK"
