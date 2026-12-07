#!/usr/bin/env bash
# End-to-end checks of 21 on kind, after scripts/deploy-local.sh:
#   1 OpenBao unsealed; our running pods carry digests; ExternalSecrets Ready (synced from OpenBao now, not stale),
#     Secrets oauth2-clients and realm-21-secrets made by External Secrets
#   2 OpenBao -> Keycloak: Ordering's client secret (from OpenBao, never printed) gets a client-credentials token
#   3 the shop through the BFF: alice logs in with her password from OpenBao, orders (Ordering -> Inventory with the
#     client secret from OpenBao)
#   4 HTTPS with the CA of cert-manager (from the host when port 443 is mapped, otherwise from a pod)
#   5 admission in hephaestus-21 (server-side dry run): our signed image passes, by tag it is pinned to its digest;
#     unsigned, foreign key, fixable CRITICAL, a tag moved to an unsigned image after signing, an unsigned init
#     container and a foreign registry are denied with Kyverno's message; so is kubectl debug with a foreign or an
#     unsigned image (ephemeral containers)
#   6 Audit outside 21: the unsigned image runs in a scratch namespace and a policy report records the failure
#   7 OpenBao restarts unsealed by itself (static seal); the ExternalSecrets sync again, with the same values
#   8 a re-sync keeps what is in OpenBao: a changed secret is not overwritten by the seeding (PushSecret IfNotExists),
#     the seal key is not regenerated (CreatedOnce); the changed secret is put back afterwards
# Variant images are built once (scripts/supply.sh) and reused from target/supply/variants.txt.
#   21-supply-chain-secrets/scripts/e2e.sh
set -Eeuo pipefail
cd "$(dirname "$0")/.."   # 21-supply-chain-secrets
source scripts/lib.sh
trap 'echo "FAIL  line $LINENO: $BASH_COMMAND" >&2' ERR
trap 'MSYS_NO_PATHCONV=1 kubectl delete namespace supply-audit --wait=false >/dev/null 2>&1 || true
      k delete pod debug-target --wait=false >/dev/null 2>&1 || true; cleanup_lib' EXIT
mkdir -p target/e2e

echo "==> 1. what runs, and where its secrets came from"
bao_unsealed
! MSYS_NO_PATHCONV=1 kubectl -n "$BAO_NS" get secret openbao-init >/dev/null 2>&1 \
    || fail "Secret $BAO_NS/openbao-init exists: a root token from before the declarative OpenBao (docs/start.md, migration)"
ok "OpenBao unsealed by itself; no root token or unseal key in the cluster"
running=$(k get pods -o jsonpath='{range .items[*]}{.status.phase} {.spec.containers[0].image}{"\n"}{end}' \
    | tr -d '\r' | awk '$1 == "Running" { print $2 }')
for d in gateway ordering inventory; do
    images=$(grep "/hephaestus/supply-${d}[@:]" <<< "$running" || true)
    [ -n "$images" ] || fail "no running pod of $d"
    while read -r image; do
        case "$image" in "$REGISTRY_CLUSTER/hephaestus/supply-$d@sha256:"*) ;; *) fail "a pod of $d runs $image" ;; esac
    done <<< "$images"
done
ok "the running pods of gateway, ordering, inventory have images of the local registry by digest"
k wait --for=condition=Ready externalsecret/oauth2-clients --timeout=60s >/dev/null \
    || fail "ExternalSecret oauth2-clients not Ready: no sync from OpenBao (sealed? docs/start.md, the seal key)"
MSYS_NO_PATHCONV=1 kubectl -n keycloak wait --for=condition=Ready externalsecret/realm-21-secrets --timeout=60s >/dev/null \
    || fail "ExternalSecret realm-21-secrets not Ready: no sync from OpenBao (sealed? docs/start.md, the seal key)"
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
denied() {   # denied <label> <answer of the API server> <policy> <text in the message>
    case "$2" in *"denied the request"*"$3"*) ;; *) fail "$1 not denied by $3: $2" ;; esac
    grep -q -- "$4" <<< "$2" || fail "$1: message without '$4': $2"
    echo "$1|$3|$(sed -n 's/.*denied the request: //p' <<< "$2" | sed -n 1p)" >> target/e2e/admission.txt
    ok "$1: denied by $3"
}
expect_denied() { denied "$1" "$(admit "$2")" "$3" "$4"; }   # expect_denied <label> <image> <policy> <text>
: > target/e2e/admission.txt
# variants first, as assignments: a variant that cannot be built stops here with its log, not as "--image is required"
unsigned=$(variant unsigned)
foreign=$(variant foreign-key)
vulnerable=$(variant vulnerable)
expect_denied unsigned "$unsigned" supply-21-signed-images-key "not signed"
expect_denied "foreign key" "$foreign" supply-21-signed-images-key "not signed"
expect_denied "fixable CRITICAL" "$vulnerable" supply-21-signed-images-key "CRITICAL"
expect_denied "foreign registry" docker.io/library/nginx:1.29 supply-21-allowed-registries "registry not allowed"
# by tag: Kyverno resolves the tag, verifies what it points to and writes that digest into the pod (mutateDigest)
tagged="${good%@*}:e2e-tag"
registry_tag "$good" e2e-tag || fail "tag e2e-tag in the local registry"
image=$(admit "$tagged" -o jsonpath='{.spec.containers[0].image}')
case "$image" in "${good%@*}"*"@${good#*@}") ;; *) fail "signed image by tag: admitted as '$image', not pinned to ${good#*@}" ;; esac
ok "signed image by tag: admitted, pinned to its digest"
# the tag moved to another image after signing: the signature belongs to the digest, not to the tag
registry_tag "$unsigned" e2e-tag || fail "move tag e2e-tag"
expect_denied "tag moved to an unsigned image" "$tagged" supply-21-signed-images-key "not signed"
denied "unsigned init container" "$(admit "$good" --overrides='{"spec": {"initContainers": [{"name": "sneak", "image": "'"$unsigned"'"}]}}')" \
    supply-21-signed-images-key "not signed"
# kubectl debug adds an ephemeral container to a running pod (subresource pods/ephemeralcontainers)
k run debug-target --image="$CURL_IMAGE" --restart=Never --command -- sleep 600 >/dev/null
k wait --for=condition=Ready pod/debug-target --timeout=120s >/dev/null
denied "kubectl debug, foreign registry" "$(k debug debug-target --image=docker.io/library/nginx:1.29 --container=d1 -- true 2>&1 | tr -d '\r' || true)" \
    supply-21-allowed-registries "registry not allowed"
denied "kubectl debug, unsigned" "$(k debug debug-target --image="$unsigned" --container=d2 -- true 2>&1 | tr -d '\r' || true)" \
    supply-21-signed-images-key "not signed"

echo "==> 6. Audit outside 21"
MSYS_NO_PATHCONV=1 kubectl create namespace supply-audit --dry-run=client -o yaml | kubectl apply -f - >/dev/null
MSYS_NO_PATHCONV=1 kubectl -n supply-audit run unsigned --image="$unsigned" --restart=Never -o name >/dev/null \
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

echo "==> 7. OpenBao restarts unsealed"
secret_hash() { k get secret oauth2-clients -o jsonpath='{.data}' | sha256sum | cut -c1-16; }
seal_hash() { MSYS_NO_PATHCONV=1 kubectl -n "$BAO_NS" get secret openbao-seal -o jsonpath='{.data.key}' | sha256sum | cut -c1-16; }
before=$(secret_hash); seal0=$(seal_hash)
uid0=$(MSYS_NO_PATHCONV=1 kubectl -n "$BAO_NS" get pod "$BAO_POD" -o jsonpath='{.metadata.uid}')
bao_forward_stop
MSYS_NO_PATHCONV=1 kubectl -n "$BAO_NS" delete pod "$BAO_POD" >/dev/null
# the new pod, not the old one while it terminates
for _ in $(seq 1 60); do
    uid=$(MSYS_NO_PATHCONV=1 kubectl -n "$BAO_NS" get pod "$BAO_POD" -o jsonpath='{.metadata.uid}' 2>/dev/null || true)
    [ -n "$uid" ] && [ "$uid" != "$uid0" ] && break
    sleep 2
done
[ -n "$uid" ] && [ "$uid" != "$uid0" ] || fail "no new OpenBao pod after the delete"
MSYS_NO_PATHCONV=1 kubectl -n "$BAO_NS" wait --for=condition=Ready "pod/$BAO_POD" --timeout=300s >/dev/null
t0=$(now)
bao_forward
until [ "$(bao_api GET sys/seal-status none | json 'd["sealed"]')" = False ]; do
    [ "$(( $(now) - t0 ))" -lt 180 ] || fail "OpenBao still sealed 180 s after its restart (static seal)"
    sleep 2
done
ok "OpenBao restarted and unsealed itself in $(( $(now) - t0 )) s"
k annotate externalsecret oauth2-clients force-sync="$(date +%s)" --overwrite >/dev/null
k wait --for=condition=Ready externalsecret/oauth2-clients --timeout=120s >/dev/null || fail "ExternalSecret not Ready after the restart"
[ "$(secret_hash)" = "$before" ] || fail "Secret oauth2-clients changed across the OpenBao restart"
ok "ExternalSecrets synced again, same values"

echo "==> 8. a re-sync keeps what is in OpenBao"
bao_operator
bao_api GET secret/data/hephaestus-21/oauth2 > "$PRIV/oauth2-before.json"
python3 -c 'import json, secrets, sys
d = json.load(open(sys.argv[1]))["data"]["data"]; d["ordering"] = "e2e-" + secrets.token_urlsafe(18)
print(json.dumps({"data": d}))' "$PRIV/oauth2-before.json" > "$PRIV/oauth2-changed.json"
changed=$(json 'd["data"]["ordering"]' < "$PRIV/oauth2-changed.json" | sha256sum | cut -c1-16)
# put the secret back whatever happens below: a changed secret Keycloak does not know would break Ordering at its next start
restore_oauth2() {
    python3 -c 'import json, sys; print(json.dumps({"data": json.load(open(sys.argv[1]))["data"]["data"]}))' "$PRIV/oauth2-before.json" \
        | bao_api POST secret/data/hephaestus-21/oauth2 >/dev/null
}
trap 'restore_oauth2 || echo "FAIL  could not put secret/hephaestus-21/oauth2 back (docs/start.md)" >&2
      MSYS_NO_PATHCONV=1 kubectl delete namespace supply-audit --wait=false >/dev/null 2>&1 || true
      k delete pod debug-target --wait=false >/dev/null 2>&1 || true; cleanup_lib' EXIT
bao_api POST secret/data/hephaestus-21/oauth2 < "$PRIV/oauth2-changed.json" >/dev/null || fail "write a changed secret"
k annotate pushsecret --all force-sync="$(date +%s)" --overwrite >/dev/null
MSYS_NO_PATHCONV=1 kubectl -n "$BAO_NS" annotate externalsecret openbao-seal force-sync="$(date +%s)" --overwrite >/dev/null
sleep 30
k wait --for=condition=Ready pushsecret --all --timeout=60s >/dev/null || fail "PushSecrets not Ready after the re-sync"
[ "$(bao_api GET secret/data/hephaestus-21/oauth2 | json 'd["data"]["data"]["ordering"]' | sha256sum | cut -c1-16)" = "$changed" ] \
    || fail "the seeding overwrote a changed secret (PushSecret IfNotExists)"
[ "$(seal_hash)" = "$seal0" ] || fail "the seal key changed on a re-sync (CreatedOnce)"
ok "re-sync: the changed secret stays, the seal key stays"
restore_oauth2 || fail "put the secret back"
k annotate externalsecret oauth2-clients force-sync="$(date +%s)" --overwrite >/dev/null
for _ in $(seq 1 30); do [ "$(secret_hash)" = "$before" ] && break; sleep 2; done
[ "$(secret_hash)" = "$before" ] || fail "Secret oauth2-clients not back to its value"
ok "the secret is back (OpenBao and Secret oauth2-clients)"

echo "E2E OK"
