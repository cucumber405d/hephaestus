#!/usr/bin/env bash
# The life cycle of the platform APIs on kind (profile crossplane):
#   the team's App (Argo CD) is Ready and the catalog answers through the ingress;
#   a second App made here: Ready, scaled 1 -> 2 by its spec, a deleted Deployment comes back (drift);
#   the API server rejects invalid Databases (OpenAPI enum, CEL rule) before anything is composed;
#   deleting the App removes everything it composed, the database included.
#   25-crossplane/scripts/e2e.sh        (after platform/bootstrap.sh crossplane <branch>; ~10-15 min)
# Needs kubectl, curl.
set -euo pipefail
cd "$(dirname "$0")/.."   # 25-crossplane
source scripts/lib.sh
E2E=catalog-e2e
cleanup() { k delete "$APP" "$E2E" --ignore-not-found --wait=false >/dev/null 2>&1 || true; }
trap cleanup EXIT

echo "==> the platform APIs"
deadline=$(( $(now) + 600 ))
until kubectl get xrd apps.platform.hephaestus.ibikus.de -o jsonpath='{.status.conditions[?(@.type=="Established")].status}' 2>/dev/null | grep -q True; do
    [ "$(now)" -lt "$deadline" ] || fail "XRD apps.platform.hephaestus.ibikus.de not Established in 10 min"
    sleep 5
done
ok "XRDs Database and App established"

echo "==> the team's App (Argo CD)"
deadline=$(( $(now) + 600 ))
until k get "$APP" catalog >/dev/null 2>&1; do
    [ "$(now)" -lt "$deadline" ] || fail "no App catalog in $NS (Application crossplane-team)"
    sleep 5
done
started=$(now)
wait_ready "$APP/catalog" 900
ok "App catalog Ready after $(( $(now) - started ))s: $(k get "$APP" catalog -o jsonpath='{.status.url}')"
for _ in $(seq 1 30); do
    [ "$(code "$HOST" "$INGRESS/api/categories")" = 200 ] && break
    sleep 2
done
[ "$(code "$HOST" "$INGRESS/api/categories")" = 200 ] || fail "the catalog does not answer through the ingress"
ok "GET http://$HOST/api/categories: 200"
k get "$DB",cluster.postgresql.cnpg.io,job,deployment,service,httproute -o name | sed 's/^/      /'

echo "==> a second App: scale and drift"
k apply -f - >/dev/null <<YAML
apiVersion: platform.hephaestus.ibikus.de/v1alpha1
kind: App
metadata:
  name: $E2E
spec:
  image: $(k get "$APP" catalog -o jsonpath='{.spec.image}')
  replicas: 1
  host: e2e.$HOST
  database:
    size: small
YAML
started=$(now)
wait_ready "$APP/$E2E" 900
ok "App $E2E Ready after $(( $(now) - started ))s"
k patch "$APP" "$E2E" --type=merge -p '{"spec":{"replicas":2}}' >/dev/null
deadline=$(( $(now) + 300 ))
until [ "$(k get deployment "$E2E" -o jsonpath='{.status.availableReplicas}' 2>/dev/null)" = 2 ]; do
    [ "$(now)" -lt "$deadline" ] || fail "Deployment $E2E not scaled to 2 in 5 min"
    sleep 5
done
ok "spec.replicas 2: the Deployment has 2 available replicas"
k delete deployment "$E2E" --wait=true >/dev/null
started=$(now)
deadline=$(( $(now) + 300 ))
until [ "$(k get deployment "$E2E" -o jsonpath='{.status.availableReplicas}' 2>/dev/null)" = 2 ]; do
    [ "$(now)" -lt "$deadline" ] || fail "the deleted Deployment did not come back in 5 min"
    sleep 5
done
ok "drift: the deleted Deployment is back after $(( $(now) - started ))s"

echo "==> invalid input never reaches a composition"
out=$(k apply --dry-run=server -f test/invalid/database-huge.yaml 2>&1) && fail "size: huge accepted"
echo "$out" | grep -q 'Unsupported value: "huge"' || fail "unexpected rejection: $out"
ok "size: huge rejected by the schema"
out=$(k apply --dry-run=server -f test/invalid/database-medium-16.yaml 2>&1) && fail "medium + 16 accepted"
echo "$out" | grep -q 'a medium database needs postgresVersion 17' || fail "unexpected rejection: $out"
ok "medium + postgresVersion 16 rejected by the CEL rule"

echo "==> delete the App"
k delete "$APP" "$E2E" --wait=false >/dev/null
started=$(now)
deadline=$(( $(now) + 300 ))
while k get cluster.postgresql.cnpg.io "$E2E-db" >/dev/null 2>&1 || k get deployment "$E2E" >/dev/null 2>&1 \
    || [ -n "$(k get pod -l "app.kubernetes.io/name=$E2E" -o name 2>/dev/null)" ]; do
    [ "$(now)" -lt "$deadline" ] || fail "after deleting App $E2E something is left: $(k get cluster.postgresql.cnpg.io,deployment,pod -o name | grep "$E2E" | tr '\n' ' ')"
    sleep 5
done
ok "App deleted: its Deployment, pods and database are gone after $(( $(now) - started ))s"
echo "E2E OK"
