#!/usr/bin/env bash
# SonarQube quality gate for one subproject: starts the local SonarQube (compose.yaml) unless SONAR_SKIP_COMPOSE=1
# (CI service container), replaces the default admin password with a generated one, creates an analysis token,
# applies sonar/quality-gate.json as the default gate, runs "verify" + the scanner (coverage from JaCoCo), waits for
# the server-side analysis and exits 1 when the gate is not OK. Secrets live only in a private state dir
# (22-quality-gates/target/sonar-state) and in curl config files - never on a command line or in the output.
#   22-quality-gates/scripts/sonar.sh 02-rest-service
#   SONAR_COVERAGE_MIN=99 22-quality-gates/scripts/sonar.sh 02-rest-service    # overrides the coverage condition
set -euo pipefail
sp="${1:?usage: sonar.sh <NN-subproject>}"
cd "$(dirname "$0")/../.."   # repository root
url="${SONAR_URL:-http://localhost:9000}"
state=22-quality-gates/target/sonar-state; mkdir -p "$state"; chmod 700 "$state"
log=22-quality-gates/target/sonar-$sp.log
die() { echo "FAIL  $*" >&2; exit 1; }
admin_cfg="$state/curl-admin"
api() { curl -sS -f -K "$admin_cfg" "$@"; }   # admin calls; the password stays in the config file
curl_cfg() { umask 077; printf 'user = "%s"\n' "$2" > "$1"; }

if [ "${SONAR_SKIP_COMPOSE:-0}" != 1 ]; then
    docker compose -f 22-quality-gates/compose.yaml up -d --quiet-pull >/dev/null 2>&1 || die "docker compose up failed"
fi
echo "waiting for SonarQube at $url ..."
for _ in $(seq 1 90); do
    [ "$(curl -s "$url/api/system/status" | python3 -c 'import json,sys; print(json.load(sys.stdin).get("status",""))' 2>/dev/null)" = UP ] && break
    sleep 5
done
[ "$(curl -s "$url/api/system/status" | python3 -c 'import json,sys; print(json.load(sys.stdin).get("status",""))' 2>/dev/null)" = UP ] \
    || die "SonarQube not UP after 7.5 minutes"

# admin: a known server -> the password from the state dir; a fresh server (first run, or after "compose down"
# with a stale state dir) still has admin/admin -> replace it with a generated one. The new password goes to curl
# from a file (--data-urlencode name@file), never as an argument.
valid() { [[ "$(api "$url/api/authentication/validate" 2>/dev/null)" == *'"valid":true'* ]]; }
fresh=1
if [ -s "$state/admin-password" ]; then
    curl_cfg "$admin_cfg" "admin:$(cat "$state/admin-password")"
    valid && fresh=0
fi
if [ "$fresh" = 1 ]; then
    curl_cfg "$admin_cfg" "admin:admin"
    (umask 077; printf 'Hx%s!9a' "$(python3 -c 'import secrets; print(secrets.token_urlsafe(24))')" > "$state/admin-password.new")
    api -X POST "$url/api/users/change_password" --data-urlencode "login=admin" \
        --data-urlencode "previousPassword=admin" --data-urlencode "password@$state/admin-password.new" >/dev/null \
        || die "neither the stored nor the default admin password works: 'docker compose -f 22-quality-gates/compose.yaml down' and retry"
    mv "$state/admin-password.new" "$state/admin-password"
    curl_cfg "$admin_cfg" "admin:$(cat "$state/admin-password")"
    valid || die "the new admin password is not accepted"
fi
echo "ok    admin authenticated"

# quality gate: recreated from sonar/quality-gate.json, set as default (new projects get it)
python3 - "$state" "${SONAR_COVERAGE_MIN:-}" <<'PY' > "$state/gate-calls"
import json, sys
gate = json.load(open("22-quality-gates/sonar/quality-gate.json"))
for c in gate["conditions"]:
    if c["metric"] == "coverage" and sys.argv[2]:
        c["error"] = sys.argv[2]
    print(gate["name"], c["metric"], c["op"], c["error"])
PY
gate=$(head -1 "$state/gate-calls" | cut -d' ' -f1)
# a default gate cannot be destroyed: hand "default" back to the built-in gate first (re-runs)
api -X POST "$url/api/qualitygates/set_as_default" --data-urlencode "name=Sonar way" >/dev/null 2>&1 || true
api -X POST "$url/api/qualitygates/destroy" --data-urlencode "name=$gate" >/dev/null 2>&1 || true
api -X POST "$url/api/qualitygates/create" --data-urlencode "name=$gate" >/dev/null || die "cannot create gate $gate"
while read -r name metric op error; do
    api -X POST "$url/api/qualitygates/create_condition" --data-urlencode "gateName=$name" \
        --data-urlencode "metric=$metric" --data-urlencode "op=$op" --data-urlencode "error=$error" >/dev/null \
        || die "condition $metric $op $error rejected by SonarQube"
    echo "ok    condition: fails when $metric $op $error"
done < "$state/gate-calls"
api -X POST "$url/api/qualitygates/set_as_default" --data-urlencode "name=$gate" >/dev/null || die "cannot set default gate"

# analysis token, kept in the environment of the scanner only
token=$(api -X POST "$url/api/user_tokens/generate" --data-urlencode "name=hephaestus-$(date +%s)" \
    --data-urlencode "type=GLOBAL_ANALYSIS_TOKEN" | python3 -c 'import json,sys; print(json.load(sys.stdin)["token"])') \
    || die "cannot create an analysis token"
version=$(sed -n 's:.*<sonar-maven-plugin.version>\(.*\)</sonar-maven-plugin.version>.*:\1:p' pom.xml)
echo "analysing $sp (clean verify + scanner $version, log $log) ..."
# clean: JaCoCo appends to jacoco.exec - data of earlier runs (deleted tests) would inflate the coverage
SONAR_TOKEN="$token" ./mvnw -B -ntp -f "$sp/pom.xml" clean verify \
    "org.sonarsource.scanner.maven:sonar-maven-plugin:$version:sonar" \
    -Dsonar.host.url="$url" -Dsonar.projectKey="hephaestus-$sp" -Dsonar.projectName="$sp" > "$log" 2>&1 \
    || { tail -30 "$log" >&2; die "verify/scanner failed: $log"; }
unset token

# server-side analysis -> gate status
task=$(sed -n 's/^ceTaskId=//p' "$sp/target/sonar/report-task.txt")
[ -n "$task" ] || die "no ceTaskId in $sp/target/sonar/report-task.txt"
for _ in $(seq 1 120); do
    ce=$(api "$url/api/ce/task?id=$task" | python3 -c 'import json,sys; t=json.load(sys.stdin)["task"]; print(t["status"], t.get("analysisId",""))')
    case "${ce%% *}" in SUCCESS) break ;; FAILED|CANCELED) die "analysis task $task: ${ce%% *}" ;; esac
    sleep 5
done
[ "${ce%% *}" = SUCCESS ] || die "analysis task $task did not finish in 10 minutes"
echo "dashboard: $url/dashboard?id=hephaestus-$sp"
api "$url/api/qualitygates/project_status?analysisId=${ce#* }" | python3 22-quality-gates/scripts/sonar_gate.py
