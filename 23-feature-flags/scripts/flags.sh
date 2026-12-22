#!/usr/bin/env bash
# Switches the flags of the running Compose stack (the copy in the "flags" volume) or, with --kube, of the cluster
# (the ConfigMap feature-flags in hephaestus-23, which Argo CD leaves alone); flagd picks the change up.
#   scripts/flags.sh [--kube] show
#   scripts/flags.sh [--kube] set order-intake on|off
#   scripts/flags.sh [--kube] set order-stock-precheck <percent>
#   scripts/flags.sh [--kube] set max-order-lines-wholesale <n>
#   scripts/flags.sh [--kube] reset             (back to flags/flags.json from the repo)
# The edited file passes scripts/check-flags.py before it goes in. Compose: flagd must be running. Kubernetes: the
# kubelet refreshes the mounted file with a delay of up to ~1-2 min.
set -euo pipefail

cd "$(dirname "$0")/.."   # 23-feature-flags
PROJECT="${PROJECT:-hephaestus-23}"
TMP=target/flags.json.edit
# Git Bash would rewrite "flagd:/flags/..." as a Windows path
export MSYS_NO_PATHCONV=1

KUBE=false
if [ "${1:-}" = "--kube" ]; then
    KUBE=true
    shift
fi

compose() { docker compose -p "$PROJECT" "$@"; }
k() { kubectl -n hephaestus-23 "$@"; }
pull() {
    mkdir -p target
    if $KUBE; then
        k get configmap feature-flags -o 'jsonpath={.data.flags\.json}' > "$TMP"
    else
        compose cp flagd:/flags/flags.json "$TMP" >/dev/null
    fi
}
push() {
    python3 scripts/check-flags.py "$TMP" >/dev/null || { python3 scripts/check-flags.py "$TMP"; exit 1; }
    if $KUBE; then
        # A merge patch of data only: Argo CD ignores /data of this ConfigMap, so the change stays
        python3 -c 'import json, sys; print(json.dumps({"data": {"flags.json": open(sys.argv[1], encoding="utf-8").read()}}))' \
            "$TMP" > target/flags.patch.json
        k patch configmap feature-flags --type merge --patch-file target/flags.patch.json >/dev/null
    else
        # flagd notices a change by the file's modification time, and docker cp carries it in whole seconds: a second
        # switch within the second of the first would leave the time unchanged and go unnoticed. So the new file gets
        # a modification time in a later second than the one in the volume.
        compose cp flagd:/flags/flags.json target/flags.json.live >/dev/null
        local live
        live=$(stat -c %Y target/flags.json.live)
        while [ "$(date +%s)" -le "$live" ]; do sleep 0.2; done
        touch "$TMP"
        compose cp "$TMP" flagd:/flags/flags.json >/dev/null
    fi
}

case "${1:-}" in
show)
    pull
    cat "$TMP"
    ;;
set)
    [ $# -eq 3 ] || { echo "usage: $0 set <setting> <value>" >&2; exit 2; }
    pull
    python3 scripts/flags_edit.py "$TMP" "$2" "$3"
    push
    echo "$2 = $3"
    ;;
reset)
    mkdir -p target && cp flags/flags.json "$TMP"
    push
    echo "flags reset to flags/flags.json"
    ;;
*)
    sed -n '2,10p' "$0" >&2
    exit 2
    ;;
esac
