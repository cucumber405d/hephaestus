#!/usr/bin/env bash
# The catalog database really is backed up into the storage outside the cluster. Every result is looked up in the
# storage itself (SeaweedFS admin shell), not only in the status that the operator reports:
#   1. the catalog answers on http://backup.localtest.me, archive_timeout bounds the RPO to 60 s,
#   2. a new WAL segment is in the bucket within 90 s,
#   3. an on-demand base backup completes and is in the bucket.
#   29-backup-dr/scripts/test/archiving.sh      (after platform/bootstrap.sh backup and scripts/s3-up.sh)
set -euo pipefail
cd "$(dirname "$0")/../.."   # 29-backup-dr
source scripts/lib.sh

kubectl get namespaces >/dev/null || { echo "ERROR the cluster does not answer, nothing was tested" >&2; exit 2; }
storage_answers || { echo "ERROR the storage does not answer (scripts/s3-up.sh), nothing was tested" >&2; exit 2; }
cluster_exists "$DB" || fail "no database cluster $NS/$DB"
k wait clusters.postgresql.cnpg.io "$DB" --for=condition=Ready --timeout=300s >/dev/null || fail "$DB is not ready"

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

segment=$(current_segment)
before=$(stored "$DB/wals/${segment:0:16}")
if grep -q "^$segment" <<<"$before"; then fail "$segment is in the bucket before it was closed"; fi
sql -c "SELECT pg_switch_wal()" >/dev/null
started=$(now)
wait_archived "$segment" 90 || { archiving_diagnosis; fail "WAL segment $segment is not in the bucket after 90 s"; }
ok "WAL segment $segment is in the bucket after $(($(now) - started))s"

backup="archiving-test-$(now)"
trap 'k delete backups.postgresql.cnpg.io "$backup" --ignore-not-found --wait=false >/dev/null 2>&1 || true' EXIT
started=$(now)
take_backup "$backup"
files=$(stored "$DB/base/$BACKUP_ID")
grep -q '^backup.info' <<<"$files" && grep -q '^data.tar' <<<"$files" \
    || fail "base backup $BACKUP_ID is not complete in the bucket: $(tr '\n' ' ' <<<"$files")"
ok "base backup $BACKUP_ID completed after $(($(now) - started))s and is in the bucket"
echo "ARCHIVING OK"
