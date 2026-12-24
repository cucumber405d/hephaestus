#!/usr/bin/env bash
# Registers (or updates) the Debezium connector "catalog-items" and waits until it and its task run. Idempotent. Run it
# when the catalog is up: its migration creates the publication the connector needs.
#   30-polyglot-persistence/scripts/register-connector.sh
set -euo pipefail
cd "$(dirname "$0")/.."   # 30-polyglot-persistence
# shellcheck source=lib.sh
. scripts/lib.sh
NAME=catalog-items

for _ in $(seq 1 90); do [ "$(code "$CONNECT/connectors")" = "200" ] && break; sleep 2; done
answer=$(curl -s -w '\n%{http_code}' -X PUT "$CONNECT/connectors/$NAME/config" \
    -H 'Content-Type: application/json' --data @connect/catalog-items.json)
case "${answer##*$'\n'}" in
    200 | 201) ;;
    *) echo "register $NAME: $answer" >&2; exit 1 ;;
esac

state=""
for _ in $(seq 1 30); do
    state=$(curl -sf "$CONNECT/connectors/$NAME/status" || true)
    case "$state" in
        *'"tasks":[{"id":0,"state":"RUNNING"'*) echo "connector $NAME RUNNING"; exit 0 ;;
        *'"state":"FAILED"'*) echo "connector $NAME FAILED: $state" >&2; exit 1 ;;
    esac
    sleep 2
done
echo "connector $NAME not RUNNING: $state" >&2
exit 1
