#!/usr/bin/env bash
# End-to-end checks of 21 on kind, after scripts/deploy-local.sh:
#   1 admission: our running pods carry digests; ExternalSecrets Ready, Secret oauth2-clients made by External Secrets
#   2 OpenBao -> Keycloak: Ordering's client secret (from OpenBao, never printed) gets a client-credentials token
#   3 the shop through the BFF: alice logs in with her password from OpenBao, orders (Ordering -> Inventory with the
#     client secret from OpenBao)
#   4 HTTPS with the CA of cert-manager (from the host when port 443 is mapped, otherwise from a pod)
#   5 admission in hephaestus-21 (server-side dry run): our signed image passes; unsigned, foreign key, fixable
#     CRITICAL and a foreign registry are denied with Kyverno's message
#   6 Audit outside 21: the unsigned image runs in a scratch namespace and a policy report records the failure
# Variant images are built once (scripts/supply.sh) and reused from target/supply/variants.txt.
#   21-supply-chain-secrets/scripts/e2e.sh
set -Eeuo pipefail
cd "$(dirname "$0")/.."   # 21-supply-chain-secrets
source scripts/lib.sh
trap 'echo "FAIL  line $LINENO: $BASH_COMMAND" >&2' ERR
trap 'MSYS_NO_PATHCONV=1 kubectl delete namespace supply-audit --wait=false >/dev/null 2>&1 || true; cleanup_lib' EXIT
mkdir -p target/e2e

echo "==> 1. what runs, and where its secrets came from"
for d in gateway ordering inventory; do
    image=$(k get deploy "$d" -o jsonpath='{.spec.template.spec.containers[0].image}')
    case "$image" in "$REGISTRY_CLUSTER/hephaestus/supply-$d@sha256:"*) ;; *) fail "$d runs $image" ;; esac
done
ok "gateway, ordering, inventory run images of the local registry by digest"
[ "$(k get secret oauth2-clients -o jsonpath='{.metadata.ownerReferences[0].kind}')" = ExternalSecret ] \
    || fail "Secret oauth2-clients is not owned by an ExternalSecret"
[ "$(MSYS_NO_PATHCONV=1 kubectl -n keycloak get secret realm-21-secrets -o jsonpath='{.metadata.ownerReferences[0].kind}')" = ExternalSecret ] \
    || fail "Secret realm-21-secrets is not owned by an ExternalSecret"
ok "Secrets oauth2-clients and realm-21-secrets made by External Secrets from OpenBao"

echo "==> 2. Ordering's client secret from OpenBao works at Keycloak"
code=$(pod_output token-check '{
  "spec": {"containers": [{"name": "token-check", "image": "'"$CURL_IMAGE"'",
    "env": [{"name": "SECRET", "valueFrom": {"secretKeyRef": {"name": "oauth2-clients", "key": "ordering-client-secret"}}}],
    "command": ["sh", "-c", "curl -s -o /dev/null -w %{http_code} -d grant_type=client_credentials -d client_id=ordering --data-urlencode client_secret=$SECRET http://keycloak-service.keycloak:8080/realms/hephaestus-21/protocol/openid-connect/token"]}]}}' | tail -c 3)
[ "$code" = 200 ] || fail "client credentials for ordering: $code"
ok "client credentials for ordering with the secret from OpenBao: 200"

echo "==> 3. alice through the BFF"
jar="$PRIV/alice.jar"
login_alice "$jar"
xsrf=$(awk '$6 == "XSRF-TOKEN" { print $7 }' "$jar")
status=$(web -s -b "$jar" -c "$jar" -o target/e2e/order.json -w '%{http_code}' -H 'Content-Type: application/json' \
    -H "X-XSRF-TOKEN: $xsrf" -d '{"lines":[{"sku":"ANVIL-01","quantity":1}]}' "$BASE/api/orders")
[ "$status" = 201 ] || fail "order as alice: $status $(cat target/e2e/order.json)"
ok "alice logged in (password from OpenBao), ordered: 201 (Ordering reserved at Inventory with its client credentials)"

echo "==> 4. HTTPS with the CA of cert-manager"
if code=$(web -s -o /dev/null -w '%{http_code}' --cacert target/hephaestus-21-ca.crt "https://$HOST/actuator/health/readiness" 2>/dev/null) \
        && [ "$code" = 200 ]; then
    ok "https://$HOST from the host: 200, chain verified with target/hephaestus-21-ca.crt"
else
    svc=$(MSYS_NO_PATHCONV=1 kubectl -n envoy-gateway-system get svc \
        -l gateway.envoyproxy.io/owning-gateway-name=supply-21,gateway.envoyproxy.io/owning-gateway-namespace=hephaestus-21 \
        -o jsonpath='{.items[0].spec.clusterIP}')
    code=$(pod_output tls-check '{
      "spec": {"volumes": [{"name": "ca", "configMap": {"name": "hephaestus-21-ca"}}],
        "containers": [{"name": "tls-check", "image": "'"$CURL_IMAGE"'", "volumeMounts": [{"name": "ca", "mountPath": "/ca"}],
        "command": ["curl", "-s", "-o", "/dev/null", "-w", "%{http_code}", "--cacert", "/ca/ca.crt",
          "--resolve", "'"$HOST"':443:'"$svc"'", "https://'"$HOST"'/actuator/health/readiness"]}]}}' | tail -c 3)
    [ "$code" = 200 ] || fail "https from a pod: $code"
    ok "https://$HOST from a pod (no host port 443 on this cluster): 200, chain verified"
fi

echo "==> 5. admission in hephaestus-21"
good=$(sed -n 's/^inventory=//p' target/supply/images.txt | tr -d '\r')
answer=$(admit "$good"); case "$answer" in pod/*) ;; *) fail "our signed image denied: $answer" ;; esac
ok "our signed, attested image: admitted"
expect_denied() {   # expect_denied <label> <image> <policy> <text in the message>
    local answer; answer=$(admit "$2")
    case "$answer" in *"denied the request"*"$3"*) ;; *) fail "$1 not denied by $3: $answer" ;; esac
    grep -q -- "$4" <<< "$answer" || fail "$1: message without '$4': $answer"
    echo "$1|$3|$(sed -n 's/.*denied the request: //p' <<< "$answer" | sed -n 1p)" >> target/e2e/admission.txt
    ok "$1: denied by $3"
}
: > target/e2e/admission.txt
expect_denied unsigned "$(variant unsigned)" supply-21-signed-images-key "not signed"
expect_denied "foreign key" "$(variant foreign-key)" supply-21-signed-images-key "not signed"
expect_denied "fixable CRITICAL" "$(variant vulnerable)" supply-21-signed-images-key "CRITICAL"
expect_denied "foreign registry" docker.io/library/nginx:1.29 supply-21-allowed-registries "registry not allowed"

echo "==> 6. Audit outside 21"
MSYS_NO_PATHCONV=1 kubectl create namespace supply-audit --dry-run=client -o yaml | kubectl apply -f - >/dev/null
MSYS_NO_PATHCONV=1 kubectl -n supply-audit run unsigned --image="$(variant unsigned)" --restart=Never -o name >/dev/null \
    || fail "the unsigned image was denied outside 21 (Audit must not block)"
ok "unsigned image admitted in supply-audit (Audit only)"
for _ in $(seq 1 30); do
    MSYS_NO_PATHCONV=1 kubectl -n supply-audit get policyreports -o json 2>/dev/null \
        | python3 -c 'import json, sys
items = json.load(sys.stdin)["items"]
sys.exit(0 if any(r.get("policy") == "audit-supply-images" and r.get("result") == "fail" for i in items for r in i.get("results", [])) else 1)' \
        && { ok "policy report in supply-audit: audit-supply-images fail"; break; }
    sleep 4
done
MSYS_NO_PATHCONV=1 kubectl -n supply-audit get policyreports -o json | python3 -c 'import json, sys
items = json.load(sys.stdin)["items"]
sys.exit(0 if any(r.get("policy") == "audit-supply-images" and r.get("result") == "fail" for i in items for r in i.get("results", [])) else 1)' \
    || fail "no policy report with audit-supply-images fail in supply-audit"

echo "E2E OK"
