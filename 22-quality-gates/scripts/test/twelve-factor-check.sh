#!/usr/bin/env bash
# The Twelve-Factor check on the repository, then on fixtures: a service that keeps every rule passes, and each broken
# rule is reported by its factor; a Secret with literal values outside the allow-list is reported too. Needs python3 with
# PyYAML (installed when missing).
#   22-quality-gates/scripts/test/twelve-factor-check.sh
set -euo pipefail

cd "$(dirname "$0")/../../.."
CHECK=22-quality-gates/scripts/test/twelve_factor_check.py
python3 -c "import yaml" 2>/dev/null || python3 -m pip install --quiet --user pyyaml

python3 "$CHECK" .

fixture=$(mktemp -d)
trap 'rm -rf "$fixture"' EXIT
service() { mkdir -p "$fixture/$1/src/main/resources" && cat > "$fixture/$1/src/main/resources/application.yaml"; }
service 99-good/app <<'YAML'
spring:
  lifecycle:
    timeout-per-shutdown-phase: 20s
  datasource:
    url: ${DATABASE_URL:jdbc:postgresql://localhost:5432/app}
  jpa:
    hibernate:
      ddl-auto: validate
server:
  port: ${PORT:8080}
  shutdown: graceful
management:
  endpoint:
    health:
      probes:
        enabled: true
logging:
  structured:
    format:
      console: ecs
YAML
python3 "$CHECK" "$fixture" >/dev/null || { echo "FAIL a service keeping every rule was reported"; python3 "$CHECK" "$fixture"; exit 1; }
echo "ok    fixture: a service keeping every rule passes"

service 99-bad/app <<'YAML'
spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/app
  jpa:
    hibernate:
      ddl-auto: update
server:
  port: 8080
YAML
mkdir -p "$fixture/99-bad/k8s"
cat > "$fixture/99-bad/k8s/secret.yaml" <<'YAML'
apiVersion: v1
kind: Secret
metadata:
  name: db
stringData:
  password: secret
YAML
out=$(python3 "$CHECK" "$fixture" || true)
for expected in \
    "99-bad/app/src/main/resources/application.yaml: VII server.port must come from" \
    "99-bad/app/src/main/resources/application.yaml: IX server.shutdown must be graceful" \
    "99-bad/app/src/main/resources/application.yaml: IX spring.lifecycle.timeout-per-shutdown-phase is missing" \
    "99-bad/app/src/main/resources/application.yaml: IX management.endpoint.health.probes.enabled must be true" \
    "99-bad/app/src/main/resources/application.yaml: XI logging.structured.format.console must be ecs" \
    "99-bad/app/src/main/resources/application.yaml: XII spring.jpa.hibernate.ddl-auto update" \
    "99-bad/app/src/main/resources/application.yaml: III hard-coded address" \
    "99-bad/k8s/secret.yaml: III Secret db with literal values in Git"; do
    echo "$out" | grep -qF "$expected" || { echo "FAIL not reported: $expected"; echo "$out"; exit 1; }
done
echo "$out" | grep -q "^TWELVE-FACTOR FAIL: 8 problem(s) in 2 services$" \
    || { echo "FAIL expected exactly the 8 problems of the bad fixture: $out"; exit 1; }
echo "ok    fixture: each broken rule is reported by its factor (III, VII, IX, XI, XII and a Secret in Git)"
