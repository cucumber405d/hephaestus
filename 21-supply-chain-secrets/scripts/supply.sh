#!/usr/bin/env bash
# The supply chain of one image of 21, on the laptop and in CI alike:
#   Jib (07's module, base image pinned by digest in base-image.txt) -> push to the local registry -> digest ->
#   Trivy: CycloneDX SBOM and vulnerability report (--ignore-unfixed) -> cosign attest both and cosign sign the
#   image, all with the key in OpenBao Transit (hashivault://cosign-21; the private key never leaves OpenBao), each
#   recorded in the public transparency log Rekor.
#   scripts/supply.sh <inventory|ordering|gateway>        -> line in target/supply/images.txt
#   scripts/supply.sh <module> --unsigned                  pushed and attested nowhere: no signature at all
#   scripts/supply.sh <module> --foreign-key               signed and attested with a throwaway key, not ours
#   scripts/supply.sh <module> --vulnerable                old base image with fixable CRITICALs, signed by us
#   scripts/supply.sh --pin-base                           writes base-image.txt (the current digest of the JRE)
# Every build gets its own digest (a build label); a variant's reference is the last line of output.
# Needs JDK 25, Docker, the platform's registry (platform/registry.sh) and OpenBao (platform component openbao; scripts/openbao-pubkey.sh).
set -euo pipefail
cd "$(dirname "$0")/.."   # 21-supply-chain-secrets
source scripts/lib.sh
BASE_FILE=base-image.txt
JRE="${JRE:-eclipse-temurin:25-jre}"
# 2019, with CRITICALs that have fixes since (zlib, openssl, ...); not a JRE - Jib refuses a JRE older than the
# code, and the image only has to be denied, never to run
VULNERABLE_BASE="${VULNERABLE_BASE:-debian:10.0}"

if [ "${1:-}" = --pin-base ]; then
    digest=$(docker buildx imagetools inspect "$JRE" --format '{{json .Manifest.Digest}}' | tr -d '"\r')
    case "$digest" in sha256:*) ;; *) fail "no digest for $JRE" ;; esac
    echo "$JRE@$digest" > "$BASE_FILE"
    ok "$BASE_FILE: $(cat "$BASE_FILE")"
    exit 0
fi
MODULE="${1:?module: inventory, ordering or gateway}"
VARIANT="${2:-}"
case "$MODULE" in inventory|ordering|gateway) ;; *) fail "unknown module $MODULE" ;; esac
case "$VARIANT" in ''|--unsigned|--foreign-key|--vulnerable) ;; *) fail "unknown variant $VARIANT" ;; esac
[ -s "$BASE_FILE" ] || fail "$BASE_FILE missing: scripts/supply.sh --pin-base"
base=$(tr -d '\r\n' < "$BASE_FILE")
repo="hephaestus/supply-$MODULE"
tag="local-$(date +%s)"
# A label per build: Jib builds are reproducible, so without it a rebuild has the same digest and its signatures and
# attestations pile up next to every earlier one (cosign appends) - an earlier attestation without a log entry
# then fails Kyverno's check of the new one
labels="hephaestus.build=$tag"
case "$VARIANT" in
    --vulnerable) base="$VULNERABLE_BASE"; labels="$labels,hephaestus.variant=vulnerable" ;;
    --unsigned) labels="$labels,hephaestus.variant=unsigned" ;;
    --foreign-key) labels="$labels,hephaestus.variant=foreign-key" ;;
esac
mkdir -p target/supply

echo "==> $MODULE${VARIANT:+ $VARIANT}: Jib -> $REGISTRY_HOST/$repo:$tag (base $base)"
../mvnw -B -ntp -q -f ../07-security/pom.xml -pl "$MODULE" -am package jib:build -DskipTests \
    -Dspotless.check.skip=true -Djacoco.skip=true -Djib.allowInsecureRegistries=true \
    -Djib.from.image="$base" -Djib.to.image="$REGISTRY_HOST/$repo:$tag" -Djib.container.labels="$labels"
digest=$(tr -d '\r\n' < "../07-security/$MODULE/target/jib-image.digest")
[ "$digest" = "$(registry_digest "$repo" "$tag")" ] || fail "the registry serves another digest for $repo:$tag"
ref="$REGISTRY_CLUSTER/$repo@$digest"
ok "pushed $ref"

if [ "$VARIANT" = --unsigned ]; then
    echo "ref=$ref"
    exit 0
fi

name="$MODULE${VARIANT:+-${VARIANT#--}}"
trivy() { tool "$TRIVY_IMAGE" image --quiet --insecure --cache-dir /w/target/trivy-cache "$@" "$ref"; }
trivy --format cyclonedx --output "/w/target/supply/$name.cdx.json"
trivy --format cosign-vuln --scanners vuln --ignore-unfixed --output "/w/target/supply/$name.vuln.json"
critical=$(python3 -c 'import json, sys
r = json.load(open(sys.argv[1]))["scanner"]["result"]
print(sum(1 for x in r.get("Results", []) for v in x.get("Vulnerabilities") or [] if v["Severity"] == "CRITICAL"))' \
    "target/supply/$name.vuln.json" | tr -d '\r')
components=$(python3 -c 'import json, sys; print(len(json.load(open(sys.argv[1])).get("components", [])))' \
    "target/supply/$name.cdx.json" | tr -d '\r')
ok "SBOM: $components components; fixable CRITICAL: $critical"

if [ "$VARIANT" = --foreign-key ]; then
    mkdir -p target/foreign
    printf 'COSIGN_PASSWORD=\n' > "$PRIV/foreign.env"
    [ -f target/foreign/cosign.key ] || COSIGN_ENV_FILE="$PRIV/foreign.env" cosign generate-key-pair \
        --output-key-prefix /w/target/foreign/cosign >/dev/null
    export COSIGN_ENV_FILE="$PRIV/foreign.env"
    key=/w/target/foreign/cosign.key
else
    cosign_token
    bao_forward
    key=hashivault://cosign-21
fi
# Signatures and attestations go to the public transparency log (Rekor of Sigstore): Kyverno 1.20 verifies keyed
# attestations only with a log entry (kyverno/kyverno#18054). Entries are public and permanent: the public key, the
# image digest and the attestation (SBOM, vulnerability report) of this open repository.
flags=(--yes --key "$key" --allow-http-registry --allow-insecure-registry)
cosign attest "${flags[@]}" --type cyclonedx --predicate "/w/target/supply/$name.cdx.json" "$ref" >/dev/null 2>"$PRIV/err" \
    || { cat "$PRIV/err" >&2; fail "attest SBOM"; }
cosign attest "${flags[@]}" --type vuln --predicate "/w/target/supply/$name.vuln.json" "$ref" >/dev/null 2>"$PRIV/err" \
    || { cat "$PRIV/err" >&2; fail "attest vulnerability report"; }
cosign sign "${flags[@]}" "$ref" >/dev/null 2>"$PRIV/err" || { cat "$PRIV/err" >&2; fail "sign"; }
ok "signed and attested with ${key#/w/}"

if [ -z "$VARIANT" ]; then
    # key=: the cosign-21 key the list was signed with; images of another key are dropped (deploy-local's SKIP_BUILD)
    touch target/supply/images.txt
    if [ "$(sed -n 's/^key=//p' target/supply/images.txt | tr -d '\r')" = "$(pub_key_id)" ]; then
        grep -v -e "^$MODULE=" -e '^key=' target/supply/images.txt > "$PRIV/images" || true
    else
        : > "$PRIV/images"
    fi
    { echo "key=$(pub_key_id)"; cat "$PRIV/images"; echo "$MODULE=$ref"; } > target/supply/images.txt
fi
echo "ref=$ref"
