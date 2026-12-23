#!/usr/bin/env bash
# The catalog database really is backed up into the storage outside the cluster. Every result is looked up in the
# storage itself (SeaweedFS admin shell), not only in the status that the operator reports:
#   1. the catalog answers on http://backup.localtest.me, archive_timeout bounds the RPO to 60 s,
#   2. a new WAL segment is in the bucket within 90 s,
#   3. an on-demand base backup completes and is in the bucket.
#   29-backup-dr/scripts/test/archiving.sh      (after platform/bootstrap.sh backup and scripts/s3-up.sh)
set -euo pipefail

NS=hephaestus-29
DB=catalog-db
BUCKET=hephaestus-backups
CONTAINER=hephaestus-29-s3
HOST=backup.localtest.me
PORT="${GATEWAY_PORT:-80}"

k() { MSYS_NO_PATHCONV=1 kubectl -n "$NS" "$@"; }
ok() { echo "ok    $*"; }
fail() { echo "FAIL  $*" >&2; exit 1; }
sql() { k exec "$primary" -c postgres -- psql -qAt "$@" | tr -d '\r'; }
# stored <directory in the bucket>: names of the objects in it; empty when the directory does not exist
stored() {
    MSYS_NO_PATHCONV=1 docker exec "$CONTAINER" \
        sh -c "echo 'fs.ls /buckets/$BUCKET/$1' | timeout 60 weed shell -master=$CONTAINER:9333"
}

kubectl get namespaces >/dev/null || { echo "ERROR the cluster does not answer, nothing was tested" >&2; exit 2; }
stored "" >/dev/null || { echo "ERROR the storage does not answer (scripts/s3-up.sh), nothing was tested" >&2; exit 2; }
k get clusters.postgresql.cnpg.io "$DB" >/dev/null 2>&1 || fail "no database cluster $NS/$DB"
k wait clusters.postgresql.cnpg.io "$DB" --for=condition=Ready --timeout=300s >/dev/null || fail "$DB is not ready"
primary=$(k get clusters.postgresql.cnpg.io "$DB" -o jsonpath='{.status.currentPrimary}')
[ -n "$primary" ] || fail "$DB has no primary"

code=000
for _ in $(seq 1 60); do
    code=$(curl -s -o /dev/null -w '%{http_code}' --resolve "$HOST:$PORT:127.0.0.1" "http://$HOST:$PORT/api/categories" || true)
    [ "$code" = 200 ] && break
    sleep 3
done
[ "$code" = 200 ] || fail "http://$HOST/api/categories returned $code"
ok "the catalog answers on $HOST"
timeout_setting=$(sql -c "SHOW archive_timeout")
[ "$timeout_setting" = 1min ] || fail "archive_timeout is $timeout_setting, expected 1min"
ok "archive_timeout $timeout_setting"

# A logical message is a WAL record without a row: the test leaves nothing in the tables
segment=$(sql -c "SELECT pg_logical_emit_message(true, 'archiving-test', 'x') IS NULL" \
              -c "SELECT pg_walfile_name(pg_current_wal_insert_lsn())" | tail -1)
[[ "$segment" =~ ^[0-9A-F]{24}$ ]] || fail "unexpected WAL segment name: $segment"
directory="$DB/wals/${segment:0:16}"
before=$(stored "$directory")
if grep -q "^$segment" <<<"$before"; then fail "$segment is in the bucket before it was closed"; fi
sql -c "SELECT pg_switch_wal()" >/dev/null
SECONDS=0
until stored "$directory" | grep "^$segment" >/dev/null; do
    if [ "$SECONDS" -ge 90 ]; then
        k get clusters.postgresql.cnpg.io "$DB" \
            -o jsonpath='{range .status.conditions[*]}{.type}={.status} {.message}{"\n"}{end}' >&2
        k logs "$primary" -c plugin-barman-cloud --tail=15 >&2 || true
        fail "WAL segment $segment is not in the bucket after 90 s"
    fi
    sleep 2
done
ok "WAL segment $segment is in the bucket after ${SECONDS}s"

backup="archiving-test-$(date +%s)"
trap 'k delete backups.postgresql.cnpg.io "$backup" --ignore-not-found --wait=false >/dev/null 2>&1 || true' EXIT
k create -f - >/dev/null <<YAML
apiVersion: postgresql.cnpg.io/v1
kind: Backup
metadata:
  name: $backup
spec:
  cluster:
    name: $DB
  method: plugin
  pluginConfiguration:
    name: barman-cloud.cloudnative-pg.io
YAML
SECONDS=0
phase=""
while [ "$SECONDS" -lt 300 ]; do
    phase=$(k get backups.postgresql.cnpg.io "$backup" -o jsonpath='{.status.phase}')
    case "$phase" in completed|failed) break ;; esac
    sleep 3
done
if [ "$phase" != completed ]; then
    k get backups.postgresql.cnpg.io "$backup" -o jsonpath='{.status.error}{"\n"}' >&2
    k logs "$primary" -c plugin-barman-cloud --tail=15 >&2 || true
    fail "base backup: phase ${phase:-none} after ${SECONDS}s"
fi
id=$(k get backups.postgresql.cnpg.io "$backup" -o jsonpath='{.status.backupId}')
[ -n "$id" ] || fail "the backup has no id"
files=$(stored "$DB/base/$id")
grep -q '^backup.info' <<<"$files" && grep -q '^data.tar' <<<"$files" \
    || fail "base backup $id is not complete in the bucket: $(tr '\n' ' ' <<<"$files")"
ok "base backup $id completed after ${SECONDS}s and is in the bucket"
echo "ARCHIVING OK"
