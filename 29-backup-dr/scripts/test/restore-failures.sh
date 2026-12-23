#!/usr/bin/env bash
# A recovery that cannot work ends with FAIL and the reason, not with a hang and not with an empty database:
#   1. point in time before the first base backup,
#   2. no base backup of this server in the bucket,
#   3. storage down before the recovery starts,
#   4. storage goes down when the recovery has already been ordered (no check beforehand helps): FAIL within 5 minutes.
# Stops the SeaweedFS container for a moment and starts it again.
#   29-backup-dr/scripts/test/restore-failures.sh      (after scripts/test/archiving.sh; about 2-6 minutes)
set -euo pipefail
cd "$(dirname "$0")/../.."   # 29-backup-dr
source scripts/lib.sh
NAME=catalog-db-restore-failure

storage_up() {
    docker start "$CONTAINER" >/dev/null
    for _ in $(seq 1 60); do storage_answers && return 0; sleep 2; done
    fail "the storage did not come back"
}
remove_clusters() {
    k delete clusters.postgresql.cnpg.io "$NAME" --ignore-not-found --timeout=120s >/dev/null
    k wait --for=delete pvc -l "cnpg.io/cluster=$NAME" --timeout=120s >/dev/null 2>&1 || true
}
trap 'storage_up; remove_clusters' EXIT
# expect_fail <what> <text of the reason> <command...>
expect_fail() {
    local what=$1 text=$2 out code=0 started
    shift 2
    started=$(now)
    out=$( ("$@") 2>&1 ) || code=$?
    [ "$code" != 0 ] || fail "$what: the recovery reported success"
    grep -F "$text" <<<"$out" >/dev/null || fail "$what: no reason '$text' in: $out"
    [ $(($(now) - started)) -le 330 ] || fail "$what: took $(($(now) - started))s"
    ok "$what, after $(($(now) - started))s: $(grep '^FAIL' <<<"$out" | tail -1)"
}

storage_answers || { echo "ERROR the storage does not answer (scripts/s3-up.sh), nothing was tested" >&2; exit 2; }
[ -n "$(first_base_backup "$DB")" ] || { echo "ERROR no base backup yet, nothing was tested" >&2; exit 2; }

expect_fail "point in time before the first base backup" "is before the first base backup" \
    restore_to "$NAME" 2026-01-01T00:00:00Z
SOURCE=no-such-server expect_fail "no base backup in the bucket" "no complete base backup of no-such-server" \
    restore_to "$NAME"
if cluster_exists "$NAME"; then fail "a refused recovery created a cluster"; fi

docker stop "$CONTAINER" >/dev/null
expect_fail "storage down before the recovery" "the S3 storage does not answer" restore_to "$NAME"
expect_fail "storage down during the recovery" '"level":"error"' recover "$DB" "$NAME"
storage_up
echo "RESTORE FAILURES OK"
