#!/usr/bin/env bash
# S3 storage outside the kind cluster (SeaweedFS, compose.yaml) and the way to it from pods. Idempotent; run it again
# after "kind delete cluster": data and keys live in Docker volumes, a new cluster gets the same keys.
#   1. volumes hephaestus-29-s3 (data) and hephaestus-29-s3-config (S3 keys, random, generated once),
#   2. SeaweedFS on the Docker network "kind",
#   3. bucket hephaestus-backups,
#   4. in the cluster: Secret s3-credentials (ACCESS_KEY_ID, ACCESS_SECRET_KEY) and Service s3 in hephaestus-29.
# The keys may only use this bucket. They are never printed.
#   29-backup-dr/scripts/s3-up.sh            (needs Docker, kubectl and a running kind cluster)
set -euo pipefail
cd "$(dirname "$0")/.."   # 29-backup-dr

NS=hephaestus-29
BUCKET=hephaestus-backups
CONTAINER=hephaestus-29-s3
DATA_VOLUME=hephaestus-29-s3
CONFIG_VOLUME=hephaestus-29-s3-config

fail() { echo "FAIL  $*" >&2; exit 1; }
# in_config: runs the shell script from stdin in the SeaweedFS image, with the config volume mounted
in_config() { MSYS_NO_PATHCONV=1 docker run --rm -i -v "$CONFIG_VOLUME:/config" --entrypoint /bin/sh "$IMAGE" -s; }
# weed_shell <command>: an admin command of SeaweedFS (inside the container, needs no S3 keys)
weed_shell() {
    MSYS_NO_PATHCONV=1 docker exec "$CONTAINER" \
        sh -c "echo '$1' | timeout 60 weed shell -master=$CONTAINER:9333" 2>&1
}

docker network inspect kind >/dev/null 2>&1 || fail "no Docker network 'kind': create the cluster first (platform/bootstrap.sh)"
kubectl get namespaces >/dev/null || fail "the cluster does not answer"
IMAGE=$(docker compose config --images | tr -d '\r' | head -1)
[ -n "$IMAGE" ] || fail "no image in compose.yaml"

echo "==> volumes and S3 keys"
docker volume create "$DATA_VOLUME" >/dev/null
docker volume create "$CONFIG_VOLUME" >/dev/null
in_config <<SH
set -eu
[ ! -s /config/s3.json ] || exit 0
umask 077
random() { head -c 1024 /dev/urandom | tr -dc 'A-Za-z0-9' | head -c "\$1"; }
cat > /config/s3.json.new <<JSON
{
  "identities": [
    {
      "name": "backup",
      "credentials": [
        {
          "accessKey": "\$(random 20)",
          "secretKey": "\$(random 40)"
        }
      ],
      "actions": ["Read:$BUCKET", "Write:$BUCKET", "List:$BUCKET", "Tagging:$BUCKET"]
    }
  ]
}
JSON
chown seaweed:seaweed /config/s3.json.new
mv /config/s3.json.new /config/s3.json
SH

echo "==> SeaweedFS ($IMAGE)"
docker compose up -d --wait --wait-timeout 180 \
    || { docker compose logs --tail=40 >&2; fail "SeaweedFS did not become healthy"; }

echo "==> bucket $BUCKET"
has_bucket() { grep -Eq "^[[:space:]]*${BUCKET}[[:space:]]" <<<"$1"; }
buckets=$(weed_shell s3.bucket.list) || fail "cannot list the buckets: $buckets"
if ! has_bucket "$buckets"; then
    created=$(weed_shell "s3.bucket.create -name $BUCKET") || fail "cannot create the bucket: $created"
    buckets=$(weed_shell s3.bucket.list) || fail "cannot list the buckets: $buckets"
    has_bucket "$buckets" || fail "bucket $BUCKET was not created: $created"
fi

echo "==> Secret and Service in $NS"
kubectl create namespace "$NS" --dry-run=client -o yaml | kubectl apply -f - >/dev/null
# From the volume straight into kubectl; server-side apply keeps no copy of the keys in an annotation
in_config <<SH | kubectl apply --server-side --force-conflicts -f - >/dev/null
set -eu
value() { sed -n "s/.*\"\$1\": *\"\([A-Za-z0-9]*\)\".*/\1/p" /config/s3.json | head -1; }
access=\$(value accessKey)
secret=\$(value secretKey)
[ -n "\$access" ] && [ -n "\$secret" ] || { echo "no keys in s3.json" >&2; exit 1; }
cat <<YAML
apiVersion: v1
kind: Secret
metadata:
  name: s3-credentials
  namespace: $NS
type: Opaque
stringData:
  ACCESS_KEY_ID: "\$access"
  ACCESS_SECRET_KEY: "\$secret"
YAML
SH
kubectl apply -f k8s/s3/endpoint.yaml >/dev/null
echo "ok s3 is up: http://s3.$NS.svc:8333/$BUCKET (from pods)"
