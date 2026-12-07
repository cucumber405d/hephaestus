#!/usr/bin/env bash
# Drills of 21 on kind (after deploy-local.sh and one e2e.sh, which builds the variant images):
#   1 admission table: every case through the API server (server-side dry run in hephaestus-21): verdict, policy,
#     message, latency
#   2 secret rotation of Ordering's client secret, as in production: a new random value in OpenBao, then the same
#     value in Keycloak (Admin API), External Secrets updates Secret oauth2-clients, Ordering restarts to read it;
#     meanwhile availability requests through the Gateway at 2/s (each needs Ordering's service token at
#     Inventory): when the Secret changed, when Ordering ran with it, how many requests failed
#   3 certificate renewal on demand (what cmctl renew does): when the Secret got a new certificate, when Envoy served
#     it (serial numbers from the Secret and from the TLS handshake)
# Results: target/drills/<time>/results.md (+ raw.csv). Secrets are never printed. kind on a laptop: n=1.
#   scripts/drill.sh <1..3|all>
set -Eeuo pipefail
cd "$(dirname "$0")/.."   # 21-supply-chain-secrets
source scripts/lib.sh
WHAT="${1:?drill 1..3|all}"
OUT="target/drills/$(date +%Y%m%d-%H%M%S)"
RAW="$OUT/raw.csv"
mkdir -p "$OUT"
echo "scenario,metric,value,unit,note" > "$RAW"
trap 'echo "FAIL  line $LINENO: $BASH_COMMAND" >&2' ERR
row() {   # row <scenario> <metric> <value> <unit> [note]; commas become semicolons (plain CSV)
    local note="${5:-}"
    echo "$1,${2//,/;},${3//,/;},$4,${note//,/;}" >> "$RAW"
    echo "      $2: ${3:-—}${4:+ $4}${note:+  ($note)}"
}
ms() { python3 -c 'import time; print(int(time.time() * 1000))' | tr -d '\r'; }

scenario1() {
    echo "==> scenario 1: admission"
    local good name image answer t0 t1 verdict policy message
    good=$(sed -n 's/^inventory=//p' target/supply/images.txt | tr -d '\r')
    for name in signed unsigned foreign-key vulnerable nginx; do
        case "$name" in
            signed) image="$good" ;;
            nginx) image=docker.io/library/nginx:1.29 ;;
            *) image=$(variant "$name") ;;
        esac
        t0=$(ms); answer=$(admit "$image"); t1=$(ms)
        case "$answer" in
            pod/*) verdict=admitted; policy=""; message="" ;;
            *"denied the request"*) verdict=denied
                policy=$(sed -n 's/.*Policy \(supply-21-[a-z-]*\) failed.*/\1/p; s/.*ValidatingPolicy .\(supply-21-[a-z-]*\).*/\1/p' <<< "$answer" | sed -n 1p)
                message=$(sed -n 's/.*failed: \([^;]*\).*/\1/p' <<< "$answer" | sed -n 1p)
                [ -n "$message" ] || message=$(sed -n 's/.*denied the request: //p' <<< "$answer" | cut -c1-160) ;;
            *) verdict=error; policy=""; message=$(cut -c1-160 <<< "$answer") ;;
        esac
        row 1 "$name" "$verdict" "" "${policy:+$policy: }$message"
        row 1 "admission latency ($name)" "$(( t1 - t0 ))" ms "server-side dry run; kubectl round trip included"
    done
}

# client_credentials_code: HTTP status of a client-credentials token request with Ordering's secret as the Secret
# oauth2-clients holds it now (from a pod; the secret never leaves the cluster)
client_credentials_code() {
    pod_output "rotation-check-$(date +%s%N | tail -c 6)" '{
      "spec": {"containers": [{"name": "c", "image": "'"$CURL_IMAGE"'",
        "env": [{"name": "SECRET", "valueFrom": {"secretKeyRef": {"name": "oauth2-clients", "key": "ordering-client-secret"}}}],
        "command": ["sh", "-c", "curl -s -o /dev/null -w %{http_code} -d grant_type=client_credentials -d client_id=ordering --data-urlencode client_secret=$SECRET http://keycloak-service.keycloak:8080/realms/hephaestus-21/protocol/openid-connect/token"]}]}}' | tail -c 3
}

scenario2() {
    echo "==> scenario 2: rotation of Ordering's client secret"
    local jar="$PRIV/alice.jar" hash0 t0 t_secret="" t_restart load_pid="" admin admin_token client_id code
    login_alice "$jar"
    bao_operator
    # Keycloak first: admin token and the client's id before anything changes, so that a failure here leaves both
    # sides on the old secret (admin credentials of the operator's Secret)
    MSYS_NO_PATHCONV=1 kubectl -n keycloak get secret keycloak-initial-admin -o jsonpath='{.data.password}' | base64 -d > "$PRIV/kc-admin"
    admin=$(MSYS_NO_PATHCONV=1 kubectl -n keycloak get secret keycloak-initial-admin -o jsonpath='{.data.username}' | base64 -d)
    web -s -d grant_type=password -d client_id=admin-cli -d "username=$admin" --data-urlencode "password@$PRIV/kc-admin" \
        "$KEYCLOAK/realms/master/protocol/openid-connect/token" > "$PRIV/kc-token.json"
    admin_token=$(json 'd.get("access_token", "")' < "$PRIV/kc-token.json")
    [ -n "$admin_token" ] || fail "Keycloak admin token (nothing changed yet)"
    printf 'Authorization: Bearer %s\n' "$admin_token" > "$PRIV/kc-hdr"
    client_id=$(web -s -H "@$PRIV/kc-hdr" "$KEYCLOAK/admin/realms/hephaestus-21/clients?clientId=ordering" | json 'd[0]["id"] if d else ""')
    [ -n "$client_id" ] || fail "client ordering in realm hephaestus-21 (nothing changed yet)"
    bao_api GET secret/data/hephaestus-21/oauth2 > "$PRIV/oauth2.json" || fail "read the secrets from OpenBao (nothing changed yet)"
    hash0=$(k get secret oauth2-clients -o jsonpath='{.data.ordering-client-secret}' | sha256sum | cut -c1-16)
    # load: availability through the Gateway (Ordering -> Inventory with its service token), 2 per second
    ( end=$(( $(now) + 150 ))
      while [ "$(now)" -lt "$end" ]; do
          echo "$(now) $(web -s -o /dev/null -w '%{http_code}' -b "$jar" "$BASE/api/orders/availability/HAMMER-01")"
          sleep 0.5
      done ) > "$OUT/load.txt" 2>&1 &
    load_pid=$!
    trap '[ -z "${load_pid:-}" ] || kill "$load_pid" 2>/dev/null || true; cleanup_lib' EXIT
    sleep 15
    python3 -c 'import secrets; print(secrets.token_urlsafe(24), end="")' > "$PRIV/new-secret"
    t0=$(now)
    # 1. OpenBao: a new version of secret/hephaestus-21/oauth2 with only "ordering" changed
    python3 -c 'import json, sys
d = json.load(open(sys.argv[1]))["data"]["data"]; d["ordering"] = open(sys.argv[2]).read()
print(json.dumps({"data": d}))' "$PRIV/oauth2.json" "$PRIV/new-secret" \
        | bao_api POST secret/data/hephaestus-21/oauth2 > /dev/null || fail "write the new secret to OpenBao (nothing changed)"
    # 2. Keycloak: the same value for client "ordering" (Admin API)
    python3 -c 'import json, sys; print(json.dumps({"secret": open(sys.argv[1]).read()}))' "$PRIV/new-secret" > "$PRIV/kc-body"
    code=$(web -s -o /dev/null -w '%{http_code}' -X PUT -H "@$PRIV/kc-hdr" -H 'Content-Type: application/json' \
        --data-binary "@$PRIV/kc-body" "$KEYCLOAK/admin/realms/hephaestus-21/clients/$client_id") || code=000
    if [ "$code" != 204 ]; then
        # back to the old value in OpenBao (a new KV version with the previous data), before External Secrets spreads it
        python3 -c 'import json, sys; print(json.dumps({"data": json.load(open(sys.argv[1]))["data"]["data"]}))' "$PRIV/oauth2.json" \
            | bao_api POST secret/data/hephaestus-21/oauth2 > /dev/null \
            && fail "Keycloak Admin API: $code; OpenBao set back to the old secret, nothing rotated" \
            || fail "Keycloak Admin API: $code, and OpenBao could not be set back: Keycloak has the old secret, OpenBao the new one.
      Fix: run this drill again (a new secret on both sides), or put the old value back in OpenBao by hand"
    fi
    row 2 "Keycloak updated" "$(( $(now) - t0 ))" s "after the write to OpenBao"
    # 3. External Secrets refreshes the Secret (refreshInterval 15 s)
    while [ "$(( $(now) - t0 ))" -lt 120 ]; do
        [ "$(k get secret oauth2-clients -o jsonpath='{.data.ordering-client-secret}' | sha256sum | cut -c1-16)" != "$hash0" ] \
            && { t_secret=$(( $(now) - t0 )); break; }
        sleep 1
    done
    [ -n "$t_secret" ] || fail "External Secrets did not update Secret oauth2-clients within 120 s (OpenBao and Keycloak have the new secret)"
    row 2 "Secret updated by External Secrets" "$t_secret" s "after the write to OpenBao"
    # 4. Ordering reads env at start: restart
    k rollout restart deploy/ordering >/dev/null
    k rollout status deploy/ordering --timeout=300s >/dev/null
    t_restart=$(( $(now) - t0 ))
    row 2 "Ordering restarted with the new secret" "$t_restart" s "after the write to OpenBao"
    code=$(client_credentials_code)
    row 2 "client credentials with the new secret" "$code" "" "token request with the Secret as it is now"
    wait "$load_pid" || true
    load_pid=""
    ROTATION_OK=0
    python3 - "$OUT/load.txt" "$t0" "$RAW" <<'PY2' || ROTATION_OK=1
import sys
lines = [l.split() for l in open(sys.argv[1]) if len(l.split()) == 2]
t0 = int(sys.argv[2])
total = len(lines)
failed = [(int(t), c) for t, c in lines if c != "200"]
with open(sys.argv[3], "a") as raw:
    raw.write(f"2,availability requests,{total},,through the Gateway at 2/s; 150 s\n")
    raw.write(f"2,failed requests,{len(failed)},,{' '.join(sorted(set(c for _, c in failed)))}\n")
    raw.write(f"2,failed share,{100 * len(failed) / total if total else 0:.1f},pct,\n")
    if failed:
        raw.write(f"2,first failure,{failed[0][0] - t0},s,after the write to OpenBao\n")
        raw.write(f"2,last failure,{failed[-1][0] - t0},s,after the write to OpenBao\n")
print(f"      requests {total}, failed {len(failed)}")
sys.exit(1 if failed or not total else 0)
PY2
    [ "$code" = 200 ] || ROTATION_OK=1
}

serial_secret() {
    k get secret secure-shop-21-tls -o jsonpath='{.data.tls\.crt}' | base64 -d | openssl x509 -noout -serial | tr -d '\r'
}
serial_served() {
    local svc
    svc=$(MSYS_NO_PATHCONV=1 kubectl -n envoy-gateway-system get svc \
        -l gateway.envoyproxy.io/owning-gateway-name=supply-21,gateway.envoyproxy.io/owning-gateway-namespace=hephaestus-21 \
        -o jsonpath='{.items[0].spec.clusterIP}')
    pod_output "serial-$(date +%s%N | tail -c 6)" '{
      "spec": {"volumes": [{"name": "ca", "configMap": {"name": "hephaestus-21-ca"}}],
        "containers": [{"name": "c", "image": "'"$CURL_IMAGE"'", "volumeMounts": [{"name": "ca", "mountPath": "/ca"}],
        "command": ["curl", "-s", "-o", "/dev/null", "-w", "%{certs}", "--cacert", "/ca/ca.crt",
          "--resolve", "'"$HOST"':443:'"$svc"'", "https://'"$HOST"'/actuator/health/readiness"]}]}}' \
        | awk '/BEGIN CERTIFICATE/{p=1} p{print} /END CERTIFICATE/{exit}' | openssl x509 -noout -serial | tr -d '\r'
}

scenario3() {
    echo "==> scenario 3: certificate renewal on demand"
    local before t0 t_secret="" t_served=""
    before=$(serial_secret)
    [ "$(serial_served)" = "$before" ] || fail "Envoy serves another certificate than the Secret holds"
    t0=$(now)
    k patch certificate secure-shop-21 --subresource=status --type=merge \
        -p '{"status":{"conditions":[{"type":"Issuing","status":"True","reason":"ManuallyTriggered","message":"drill"}]}}' >/dev/null
    while [ "$(( $(now) - t0 ))" -lt 120 ]; do
        [ "$(serial_secret)" != "$before" ] && { t_secret=$(( $(now) - t0 )); break; }
        sleep 1
    done
    if [ -n "$t_secret" ]; then row 3 "new certificate in the Secret" "$t_secret" s "after the renewal was triggered"
    else row 3 "new certificate in the Secret" "" s "failed: no renewal in 120 s"; return; fi
    while [ "$(( $(now) - t0 ))" -lt 180 ]; do
        [ "$(serial_served)" = "$(serial_secret)" ] && { t_served=$(( $(now) - t0 )); break; }
        sleep 2
    done
    if [ -n "$t_served" ]; then row 3 "Envoy serves the new certificate" "$(( t_served - t_secret ))" s "after the Secret changed"
    else row 3 "Envoy serves the new certificate" "" s "failed: not within 180 s"; fi
}

case "$WHAT" in
    1) scenario1 ;; 2) scenario2 ;; 3) scenario3 ;;
    all) scenario1; scenario2; scenario3 ;;
    *) fail "unknown drill $WHAT" ;;
esac
python3 scripts/drill_report.py "$RAW" > "$OUT/results.md"
cat "$OUT/results.md"
echo "results: $OUT/results.md"
# rotation must end with a working secret and without a failed request (the report is written either way)
[ "${ROTATION_OK:-0}" = 0 ] || fail "rotation: failed requests during the drill, or no token with the new secret (see $OUT/results.md)"
