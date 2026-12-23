# Shared helpers of the 29 scripts (sourced): the database, the storage outside the cluster, backups and recovery.
NS=hephaestus-29
DB=catalog-db
STORE=catalog-store
BUCKET=hephaestus-backups
CONTAINER=hephaestus-29-s3
HOST=backup.localtest.me
PORT="${GATEWAY_PORT:-80}"
RECOVERY_TIMEOUT_S="${RECOVERY_TIMEOUT_S:-300}"
LIB_ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)   # 29-backup-dr

k() { MSYS_NO_PATHCONV=1 kubectl -n "$NS" "$@"; }
ok() { echo "ok    $*"; }
fail() { echo "FAIL  $*" >&2; exit 1; }
now() { date +%s; }
cluster_exists() { k get clusters.postgresql.cnpg.io "$1" >/dev/null 2>&1; }
primary_of() { k get clusters.postgresql.cnpg.io "$1" -o jsonpath='{.status.currentPrimary}'; }
# sql <psql arguments>: as superuser in the catalog's current database cluster
sql() { k exec "$(primary_of "$DB")" -c postgres -- psql -qAt -v ON_ERROR_STOP=1 "$@" | tr -d '\r'; }

# --- the storage, seen from outside the cluster --------------------------------------------------------------------
weed_shell() {
    MSYS_NO_PATHCONV=1 docker exec "$CONTAINER" sh -c "echo '$1' | timeout 60 weed shell -master=$CONTAINER:9333"
}
storage_answers() {
    MSYS_NO_PATHCONV=1 docker exec "$CONTAINER" curl -sf -m 10 -o /dev/null http://127.0.0.1:8333/healthz 2>/dev/null
}
# stored <directory in the bucket>: names in it; empty when the directory does not exist
stored() { weed_shell "fs.ls /buckets/$BUCKET/$1" | tr -d '\r' | sed 's#/$##'; }
# first_base_backup <server>: id (UTC start time, 20261223T124103) of the oldest complete base backup, or nothing
first_base_backup() {
    local id ids
    ids=$(stored "$1/base" | grep -E '^[0-9]{8}T[0-9]{6}$' | sort || true)
    for id in $ids; do
        if stored "$1/base/$id" | grep '^backup.info' >/dev/null; then echo "$id"; return 0; fi
    done
}

# --- WAL and base backups ------------------------------------------------------------------------------------------
# current_segment: the WAL segment that holds everything committed so far. The logical message is a WAL record without
# a row: with it the segment is never empty, so archive_timeout closes it
current_segment() {
    local segment
    segment=$(sql -c "SELECT pg_logical_emit_message(true, 'hephaestus-29', 'x') IS NULL" \
                  -c "SELECT pg_walfile_name(pg_current_wal_insert_lsn())" | tail -1)
    [[ "$segment" =~ ^[0-9A-F]{24}$ ]] || fail "unexpected WAL segment name: $segment"
    echo "$segment"
}
# wait_archived <segment> <seconds>: the segment is in the bucket (it gets there when it is closed)
wait_archived() {
    local deadline=$(($(now) + $2)) directory="$DB/wals/${1:0:16}"
    until stored "$directory" | grep "^$1" >/dev/null; do
        [ "$(now)" -lt "$deadline" ] || return 1
        sleep 2
    done
}
archiving_state() {
    k get clusters.postgresql.cnpg.io "$DB" \
        -o jsonpath='{range .status.conditions[?(@.type=="ContinuousArchiving")]}{.status}{end}'
}
archiving_diagnosis() {
    k get clusters.postgresql.cnpg.io "$DB" \
        -o jsonpath='{range .status.conditions[*]}{.type}={.status} {.message}{"\n"}{end}' >&2 || true
    k logs "$(primary_of "$DB")" -c plugin-barman-cloud --tail=15 >&2 || true
}
# take_backup <name>: an on-demand base backup, waits until it is complete; sets BACKUP_ID
take_backup() {
    local phase="" deadline=$(($(now) + 300))
    k create -f - >/dev/null <<YAML
apiVersion: postgresql.cnpg.io/v1
kind: Backup
metadata:
  name: $1
spec:
  cluster:
    name: $DB
  method: plugin
  pluginConfiguration:
    name: barman-cloud.cloudnative-pg.io
YAML
    while [ "$(now)" -lt "$deadline" ]; do
        phase=$(k get backups.postgresql.cnpg.io "$1" -o jsonpath='{.status.phase}')
        case "$phase" in completed|failed) break ;; esac
        sleep 3
    done
    if [ "$phase" != completed ]; then
        k get backups.postgresql.cnpg.io "$1" -o jsonpath='{.status.error}{"\n"}' >&2
        archiving_diagnosis
        fail "base backup $1: phase ${phase:-none}"
    fi
    BACKUP_ID=$(k get backups.postgresql.cnpg.io "$1" -o jsonpath='{.status.backupId}')
    [ -n "$BACKUP_ID" ] || fail "base backup $1 has no id"
}

# --- recovery ------------------------------------------------------------------------------------------------------
# restore_to <name> [<targetTime>]: a new cluster <name> from the archive of SOURCE (default: the catalog's database),
# up to targetTime (RFC 3339, UTC) or to the end of the archive. What cannot work fails at once, with the reason.
restore_to() {
    local source="${SOURCE:-$DB}" first target
    storage_answers || fail "restore: the S3 storage does not answer (container $CONTAINER, scripts/s3-up.sh)"
    first=$(first_base_backup "$source")
    [ -n "$first" ] || fail "restore: no complete base backup of $source in the bucket"
    if [ -n "${2:-}" ]; then
        # 2026-12-23T12:41:03.12Z -> 20261223T124103, comparable with the backup ids
        target=${2%%.*}; target=${target%Z}; target=${target//[-:]/}
        [[ ! "$target" < "$first" ]] || fail "restore: $2 is before the first base backup of $source ($first UTC)"
    fi
    recover "$source" "$@"
}
# recover <source> <name> [<targetTime>]: creates the cluster and waits until it is ready; no checks beforehand
recover() {
    local source=$1 name=$2 target="${3:-}" manifest deadline failed ready
    manifest=$(cat "$LIB_ROOT/k8s/restore/catalog-db-restore.yaml.tpl")
    manifest=${manifest//@NAME@/$name}
    manifest=${manifest//@SOURCE@/$source}
    manifest=${manifest//@STORE@/$STORE}
    if [ -n "$target" ]; then
        manifest=${manifest//@TARGET_TIME@/$target}
    else
        manifest=$(sed '/recoveryTarget:/d; /@TARGET_TIME@/d' <<<"$manifest")
    fi
    k apply -f - >/dev/null <<<"$manifest"
    deadline=$(($(now) + RECOVERY_TIMEOUT_S))
    while true; do
        ready=$(k get clusters.postgresql.cnpg.io "$name" \
            -o jsonpath='{range .status.conditions[?(@.type=="Ready")]}{.status}{end}')
        [ "$ready" != True ] || return 0
        # The recovery job retries with a new pod; the second failure is not a hiccup
        failed=$(k get pods -l "cnpg.io/cluster=$name" --field-selector=status.phase=Failed -o name | tr -d '\r')
        if [ "$(grep -c . <<<"$failed")" -ge 2 ]; then
            recovery_reason "$(head -1 <<<"$failed")"
            fail "restore: the recovery of $name failed (reason above)"
        fi
        if [ "$(now)" -ge "$deadline" ]; then
            recovery_reason "$(k get pods -l "cnpg.io/cluster=$name" -o name | tr -d '\r' | head -1)"
            fail "restore: $name is not ready after ${RECOVERY_TIMEOUT_S}s (last messages above)"
        fi
        sleep 3
    done
}
# recovery_reason <pod/name>: the last errors in the logs of a recovery pod
recovery_reason() {
    [ -n "$1" ] || { echo "      no recovery pod" >&2; return 0; }
    k logs "$1" --all-containers --tail=300 2>/dev/null | grep -Ei '"level":"error"|FATAL|ERROR:' | tail -4 | cut -c1-600 >&2 || true
}

# --- Argo CD -------------------------------------------------------------------------------------------------------
APP=backup-dr
ROOT_APP=platform
app() { MSYS_NO_PATHCONV=1 kubectl -n argocd "$@"; }
# automated_sync <Application> <false|null>: null = as declared (on)
automated_sync() {
    app patch application "$1" --type merge -p "{\"spec\":{\"syncPolicy\":{\"automated\":{\"enabled\":$2}}}}" >/dev/null
}
# pause_argocd: changes in the cluster stay. The root Application first: it would switch its child on again.
# Not the annotation argocd.argoproj.io/skip-reconcile (alpha): a refresh that is already queued ignores it, and
# Argo CD v3.5 undid changes while it was set.
pause_argocd() {
    automated_sync "$ROOT_APP" false
    automated_sync "$APP" false
}
argocd_paused() {
    local name
    for name in "$ROOT_APP" "$APP"; do
        [ "$(app get application "$name" -o jsonpath='{.spec.syncPolicy.automated.enabled}')" != false ] || return 0
    done
    return 1
}
# resume_argocd: automated sync on, and one full sync. Self-healing is not enough: it syncs only what differs and skips
# hooks, so a new database would stay without its schema. operationState goes away as in the CLI and the UI: Argo CD
# merges the new state into the old one, and the resource list of an earlier partial sync would limit this one.
resume_argocd() {
    local phase running deadline
    app patch application "$APP" --type merge -p "{\"spec\":{\"syncPolicy\":{\"automated\":{\"enabled\":null}}},\"status\":{\"operationState\":null},\"operation\":{\"initiatedBy\":{\"username\":\"29-drills\"},\"retry\":{\"limit\":5},\"sync\":{\"prune\":true,\"syncOptions\":[\"CreateNamespace=true\",\"ServerSideApply=true\",\"SkipDryRunOnMissingResource=true\"]}}}" >/dev/null
    automated_sync "$ROOT_APP" null
    deadline=$(($(now) + 480))
    while true; do
        # "operation" is there until the operation is over
        running=$(app get application "$APP" -o jsonpath='{.operation.initiatedBy.username}')
        phase=$(app get application "$APP" -o jsonpath='{.status.operationState.phase}')
        if [ -z "$running" ]; then
            case "$phase" in
                Succeeded) return 0 ;;
                Failed|Error) fail "Argo CD: $(app get application "$APP" -o jsonpath='{.status.operationState.message}')" ;;
            esac
        fi
        [ "$(now)" -lt "$deadline" ] || fail "Argo CD did not finish the sync of $APP in 480 s (${phase:-no operation})"
        sleep 3
    done
}
