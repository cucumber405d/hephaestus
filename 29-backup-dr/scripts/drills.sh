#!/usr/bin/env bash
# Disaster recovery drills. Each one first proves that the failure happened, then restores from the storage outside the
# cluster, switches the catalog to the restored database and compares what the API returns with the state before.
#   1  rows deleted: DELETE without WHERE, point-in-time recovery to the moment before it
#   2  database lost: cluster and volume gone, recovery to the end of the archive
#   3  Kubernetes cluster lost: "kind delete cluster", new platform from Git, recovery from the same bucket
# Prints per drill:  row N <scenario> <before> <after> rpo=<s> rto=<s> ok|FAIL     (before/after: items:checksum)
#   rpo  what a failure at that moment loses: 1 - from the recovery target to the DELETE, 2 and 3 - since the last
#        archived WAL
#   rto  from the start of the recovery until the catalog answers from the restored database; 3 - with the platform
# Automated sync of Argo CD is off meanwhile (Applications backup-dr and platform), or it would undo the switch and
# recreate a lost database.
# At the end, also after a failure or Ctrl+C, everything goes back to the state in Git; a run that was killed is cleaned
# up by the next one.
#   29-backup-dr/scripts/drills.sh [1|2|3|all]   run drills; 3 DELETES the kind cluster "hephaestus" with everything in it
#   29-backup-dr/scripts/drills.sh reset         only go back to the state in Git
#   29-backup-dr/scripts/drills.sh new-archive   the database is new, but the bucket holds the archive of an older one
#                                                (archiving fails with "Expected empty archive"): move that aside
# Needs platform/bootstrap.sh backup, scripts/s3-up.sh, docker, kubectl, curl, python3; 3 also kind and helm.
set -euo pipefail
cd "$(dirname "$0")/.."   # 29-backup-dr
source scripts/lib.sh

WEAPONS=01900000-0000-7000-8000-000000000003
ITEMS=20
DIRTY=0
NEW_DATABASE=0   # 1: the database in the cluster is not the one that wrote the archive in the bucket
KIND_CLUSTER=hephaestus

api() { curl -s --resolve "$HOST:$PORT:127.0.0.1" -H 'Content-Type: application/json' "$@"; }
api_code() { api -m 10 -o /dev/null -w '%{http_code}' "http://$HOST:$PORT/api/items" || true; }
wait_api() {
    local deadline=$(($(now) + $1))
    until [ "$(api_code)" = 200 ]; do
        [ "$(now)" -lt "$deadline" ] || return 1
        sleep 1
    done
}
# catalog_switched: the new pod answers and the old one is gone. "rollout status" does not count terminating pods, and
# those still answer for some seconds - from the old database
catalog_switched() {
    local deadline
    k rollout status deploy/catalog --timeout=240s >/dev/null || return 1
    deadline=$(($(now) + 90))
    until [ "$(k get pods -l app.kubernetes.io/name=catalog -o name | grep -c .)" = 1 ]; do
        [ "$(now)" -lt "$deadline" ] || return 1
        sleep 1
    done
    wait_api 60
}
# checksum: "<items>:<hash>" of everything the catalog returns, in a fixed order
checksum() {
    api -f -m 30 "http://$HOST:$PORT/api/items" | python3 -c '
import hashlib, json, sys
items = sorted(json.load(sys.stdin), key=lambda item: item["id"])
print("%d:%s" % (len(items), hashlib.sha256(json.dumps(items, sort_keys=True).encode()).hexdigest()[:12]))' | tr -d '\r'
}
add_items() {
    local i code
    for i in $(seq 1 "$ITEMS"); do
        code=$(api -o /dev/null -w '%{http_code}' \
            -d "{\"name\":\"Drill blade $i\",\"price\":{\"amount\":\"$i.50\",\"currency\":\"EUR\"},\"categoryId\":\"$WEAPONS\"}" \
            "http://$HOST:$PORT/api/items")
        [ "$code" = 201 ] || fail "POST /api/items returned $code"
    done
}
# row <N> <scenario> <before> <after> <rpo> <rto>
row() {
    local verdict=ok
    [ "$3" = "$4" ] || verdict=FAIL
    echo "row $1 $2 $3 $4 rpo=${5}s rto=${6}s $verdict"
    [ "$verdict" = ok ] || fail "drill $1: the restored catalog differs from the state before the failure"
}

# --- the way back ----------------------------------------------------------------------------------------------------
# retire_archive: moves the archive of a database that is gone out of the way of the next one. Nothing is deleted: it
# stays restorable with destinationPath s3://hephaestus-backups/retired/<time>/
retire_archive() {
    local target
    storage_answers || fail "the S3 storage does not answer (scripts/s3-up.sh)"
    if ! stored "" | grep -x "$DB" >/dev/null; then return 0; fi
    target="retired/$(date -u +%Y%m%dT%H%M%S)"
    weed_shell "fs.mkdir /buckets/$BUCKET/$target" >/dev/null || fail "cannot create $target in the bucket"
    weed_shell "fs.mv /buckets/$BUCKET/$DB /buckets/$BUCKET/$target/" >/dev/null || fail "cannot move the archive"
    echo "      the archive of the lost database is now $target/$DB"
}
# replace_unready_catalog: a pod that is not ready gets a successor at once. It may hold the password of a database
# that is gone (the Secret is read only at the start), or wait up to 5 minutes in CrashLoopBackOff
replace_unready_catalog() {
    local pod ready
    k get pods -l app.kubernetes.io/name=catalog -o jsonpath='{range .items[*]}{.metadata.name}{" "}{range .status.conditions[?(@.type=="Ready")]}{.status}{end}{"\n"}{end}' \
        | tr -d '\r' | while read -r pod ready; do
            [ -z "$pod" ] || [ "$ready" = True ] || k delete pod "$pod" --ignore-not-found --wait=false </dev/null >/dev/null
        done
}
reset() {
    k delete clusters.postgresql.cnpg.io -l hephaestus.io/drill=restore --ignore-not-found --timeout=120s >/dev/null
    # their volumes too: the next drill uses the same names
    k wait --for=delete pvc -l "cnpg.io/cluster,cnpg.io/cluster!=$DB" --timeout=120s >/dev/null 2>&1 || true
    if [ "$NEW_DATABASE" = 1 ] || ! cluster_exists "$DB"; then retire_archive; fi
    NEW_DATABASE=0
    resume_argocd
    k wait clusters.postgresql.cnpg.io "$DB" --for=condition=Ready --timeout=300s >/dev/null || fail "$DB is not ready"
    replace_unready_catalog
    catalog_switched || fail "the catalog is not ready"
    [ "$(catalog_database)" = "$DB-rw" ] || fail "the catalog still uses $(catalog_database)"
    ok "state of Git: catalog on $DB, no restored clusters, Argo CD active"
}
leftovers() {
    if argocd_paused; then return 0; fi
    [ -z "$(k get clusters.postgresql.cnpg.io -l hephaestus.io/drill=restore -o name)" ] || return 0
    cluster_exists "$DB" || return 0
    [ "$(api_code)" = 200 ] || return 0
    return 1
}
# shellcheck disable=SC2329  # called by the trap
on_exit() {
    local code=$? cleaned
    trap - EXIT INT TERM
    if [ "$DIRTY" = 1 ]; then
        echo "==> back to the state in Git"
        set +e
        (set -e; reset); cleaned=$?
        if [ "$cleaned" != 0 ]; then
            echo "FAIL  cleanup incomplete: run 29-backup-dr/scripts/drills.sh reset" >&2
            [ "$code" != 0 ] || code=1
        fi
    fi
    exit "$code"
}

preflight() {
    kubectl get namespaces >/dev/null || fail "the cluster does not answer"
    app get application "$APP" >/dev/null 2>&1 || fail "no Application $APP (platform/bootstrap.sh backup)"
    storage_answers || fail "the S3 storage does not answer (scripts/s3-up.sh)"
}
# prepare: a clean start - state of Git, working archive, at least one base backup - then Argo CD paused
prepare() {
    local deadline
    if leftovers; then
        echo "==> not in the state of Git (interrupted run?)"
        DIRTY=1; reset; DIRTY=0
    fi
    k wait clusters.postgresql.cnpg.io "$DB" --for=condition=Ready --timeout=300s >/dev/null || fail "$DB is not ready"
    wait_api 120 || fail "http://$HOST/api/items does not answer"
    sql -c "SELECT pg_switch_wal()" >/dev/null
    deadline=$(($(now) + 180))
    until [ "$(archiving_state)" = True ]; do
        if [ "$(now)" -ge "$deadline" ]; then
            archiving_diagnosis
            fail "WAL archiving does not work; for 'Expected empty archive' run: drills.sh new-archive"
        fi
        sleep 3
    done
    if [ -z "$(first_base_backup "$DB")" ]; then
        take_backup "drill-base-$(now)"
        ok "first base backup $BACKUP_ID"
    fi
    DIRTY=1
    pause_argocd
}
# catalog_database: the host in the catalog's JDBC URL
catalog_database() {
    k get deployment catalog \
        -o jsonpath='{range .spec.template.spec.containers[0].env[?(@.name=="SPRING_DATASOURCE_URL")]}{.value}{end}' \
        | sed 's#^jdbc:postgresql://\([^:/]*\).*#\1#'
}
# cutover <cluster>: the catalog uses the restored database (address and the Secret with its new password)
cutover() {
    k patch deployment catalog --type strategic -p "{\"spec\":{\"template\":{\"spec\":{\"containers\":[{\"name\":\"catalog\",\"env\":[{\"name\":\"SPRING_DATASOURCE_URL\",\"value\":\"jdbc:postgresql://$1-rw:5432/catalog\"},{\"name\":\"SPRING_DATASOURCE_USERNAME\",\"valueFrom\":{\"secretKeyRef\":{\"name\":\"$1-app\",\"key\":\"username\"}}},{\"name\":\"SPRING_DATASOURCE_PASSWORD\",\"valueFrom\":{\"secretKeyRef\":{\"name\":\"$1-app\",\"key\":\"password\"}}}]}]}}}}" >/dev/null
    if cluster_exists "$DB"; then
        catalog_switched || fail "the catalog does not run on $1"
    else
        # The old database is gone, so a terminating old pod cannot answer from it
        k rollout status deploy/catalog --timeout=240s >/dev/null || fail "the catalog does not start on $1"
        wait_api 60 || fail "the catalog does not answer on $1"
    fi
}
# rows_in <cluster>: items in a restored database, asked directly - tells a wrong recovery from a wrong switch
rows_in() { k exec "$(primary_of "$1")" -c postgres -- psql -qAt -d catalog -c "SELECT count(*) FROM item" | tr -d '\r'; }

# --- drills --------------------------------------------------------------------------------------------------------
drill_1() {
    local before damaged after target rpo segment started rto
    echo "==> 1 rows deleted"
    prepare
    add_items
    # tag::drill-1[]
    before=$(checksum)
    target=$(sql -c "SELECT to_char(clock_timestamp() AT TIME ZONE 'UTC', 'YYYY-MM-DD\"T\"HH24:MI:SS.US\"Z\"')")
    sleep 2
    sql -d catalog -c "DELETE FROM item" >/dev/null
    rpo=$(sql -c "SELECT ceil(extract(epoch FROM clock_timestamp() - timestamptz '$target'))::int")
    damaged=$(checksum)
    [ "$damaged" != "$before" ] || fail "drill 1: the failure did not happen, the catalog still returns $before"
    ok "failure: the catalog returns $damaged instead of $before"
    # Recovery stops at the first transaction after the target, so the DELETE itself must be in the archive
    segment=$(current_segment)
    wait_archived "$segment" 120 || { archiving_diagnosis; fail "WAL segment $segment is not archived after 120 s"; }
    started=$(now)
    restore_to catalog-db-restore-1 "$target"
    ok "restored to $target after $(($(now) - started))s, $(rows_in catalog-db-restore-1) items in the database"
    cutover catalog-db-restore-1
    rto=$(($(now) - started))
    after=$(checksum)
    row 1 rows-deleted "$before" "$after" "$rpo" "$rto"
    # end::drill-1[]
}
drill_2() {
    local before after segment rpo started rto
    echo "==> 2 database lost"
    prepare
    add_items
    before=$(checksum)
    segment=$(current_segment)
    wait_archived "$segment" 120 || { archiving_diagnosis; fail "WAL segment $segment is not archived after 120 s"; }
    rpo=$(sql -c "SELECT ceil(extract(epoch FROM clock_timestamp() - last_archived_time))::int FROM pg_stat_archiver")
    # No orderly shutdown: PostgreSQL would archive its last WAL segment on the way out, a broken disk does not
    k delete clusters.postgresql.cnpg.io "$DB" --wait=false >/dev/null
    k delete pods -l "cnpg.io/cluster=$DB" --force --grace-period=0 >/dev/null 2>&1 || true
    k wait --for=delete "clusters.postgresql.cnpg.io/$DB" --timeout=60s >/dev/null 2>&1 || true
    k wait --for=delete pvc -l "cnpg.io/cluster=$DB" --timeout=120s >/dev/null 2>&1 || true
    if cluster_exists "$DB" || [ -n "$(k get pvc -l "cnpg.io/cluster=$DB" -o name)" ]; then
        fail "drill 2: the failure did not happen, $DB or its volume is still there"
    fi
    ok "failure: no cluster $DB, no volume"
    started=$(now)
    restore_to catalog-db-restore-2
    ok "restored to the end of the archive after $(($(now) - started))s, $(rows_in catalog-db-restore-2) items in the database"
    cutover catalog-db-restore-2
    rto=$(($(now) - started))
    after=$(checksum)
    row 2 database-lost "$before" "$after" "$rpo" "$rto"
}

# wait_application <name> <seconds>: Synced and Healthy; does not mind that it is not there yet
wait_application() {
    local deadline=$(($(now) + $2)) state
    while true; do
        state=$(app get application "$1" -o jsonpath='{.status.sync.status} {.status.health.status}' 2>/dev/null || true)
        [ "$state" != "Synced Healthy" ] || return 0
        [ "$(now)" -lt "$deadline" ] || { app get applications >&2 || true; fail "Application $1 is '$state' after $2 s"; }
        sleep 5
    done
}
drill_3() {
    local before fresh after segment rpo revision started rto log=target/drill-3-platform.log
    echo "==> 3 Kubernetes cluster lost"
    command -v kind >/dev/null && command -v helm >/dev/null || fail "drill 3 needs kind and helm"
    prepare
    add_items
    before=$(checksum)
    segment=$(current_segment)
    wait_archived "$segment" 120 || { archiving_diagnosis; fail "WAL segment $segment is not archived after 120 s"; }
    revision=$(app get application "$ROOT_APP" -o jsonpath='{.spec.source.targetRevision}')
    [ -n "$revision" ] || fail "no Git revision in the Application $ROOT_APP"
    rpo=$(sql -c "SELECT ceil(extract(epoch FROM clock_timestamp() - last_archived_time))::int FROM pg_stat_archiver")
    NEW_DATABASE=1
    kind delete cluster --name "$KIND_CLUSTER" >/dev/null 2>&1 || fail "kind delete cluster failed"
    if kind get clusters 2>/dev/null | tr -d '\r' | grep -x "$KIND_CLUSTER" >/dev/null; then
        fail "drill 3: the failure did not happen, the cluster is still there"
    fi
    ok "failure: no Kubernetes cluster $KIND_CLUSTER"
    storage_answers || fail "the storage went down with the cluster"
    [ -n "$(first_base_backup "$DB")" ] || fail "the backups are gone with the cluster"
    ok "the storage and the archive of $DB are still there"

    started=$(now)
    mkdir -p target
    ../platform/bootstrap.sh backup "$revision" >"$log" 2>&1 || { tail -20 "$log" >&2; fail "platform/bootstrap.sh"; }
    wait_application barman-cloud 900
    scripts/s3-up.sh >>"$log" 2>&1 || { tail -20 "$log" >&2; fail "scripts/s3-up.sh"; }
    wait_application "$APP" 900
    wait_api 120 || fail "http://$HOST/api/items does not answer"
    fresh=$(checksum)
    [ "$fresh" != "$before" ] || fail "drill 3: the new cluster already has the data, nothing to restore"
    ok "platform from Git after $(($(now) - started))s; the catalog returns $fresh instead of $before"
    pause_argocd
    restore_to catalog-db-restore-3
    ok "restored to the end of the archive after $(($(now) - started))s, $(rows_in catalog-db-restore-3) items in the database"
    cutover catalog-db-restore-3
    rto=$(($(now) - started))
    after=$(checksum)
    row 3 cluster-lost "$before" "$after" "$rpo" "$rto"
}
between_drills() { echo "==> back to the state in Git"; reset; DIRTY=0; }

trap on_exit EXIT
trap 'exit 130' INT TERM
case "${1:-all}" in
    1) preflight; drill_1 ;;
    2) preflight; drill_2 ;;
    3) preflight; drill_3 ;;
    all) preflight; drill_1; between_drills; drill_2; between_drills; drill_3 ;;
    reset) preflight; DIRTY=1 ;;   # the trap does it
    new-archive) preflight; retire_archive ;;
    *) echo "Usage: drills.sh [1|2|3|all|reset|new-archive]" >&2; exit 2 ;;
esac
