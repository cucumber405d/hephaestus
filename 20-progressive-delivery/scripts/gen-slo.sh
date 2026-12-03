#!/usr/bin/env bash
# Generates the Inventory SLO rules (recording rules + multi-window multi-burn-rate alerts) with Sloth from
# slo/inventory.sloth.yaml and the 1-day alert windows in slo/windows, into k8s/observability/prometheusrule-slo.yaml.
#   scripts/gen-slo.sh            regenerate the committed file
#   scripts/gen-slo.sh --check    exit 1 if the committed file (or RULES_FILE) differs from a fresh generation
# Needs Docker.
set -euo pipefail
cd "$(dirname "$0")/.."   # 20-progressive-delivery
SLOTH_IMAGE="${SLOTH_IMAGE:-ghcr.io/slok/sloth:v0.16.0}"
RULES_FILE="${RULES_FILE:-k8s/observability/prometheusrule-slo.yaml}"
# Docker Desktop on Windows wants C:/... for bind mounts; pwd -W gives that in Git Bash, plain pwd elsewhere
HOST_DIR=$({ pwd -W 2>/dev/null || pwd; })

generate() {   # $1: output path relative to 20-progressive-delivery
    MSYS_NO_PATHCONV=1 docker run --rm --user "$(id -u):$(id -g)" -v "$HOST_DIR:/w" -w /w "$SLOTH_IMAGE" generate \
        --input slo/inventory.sloth.yaml \
        --slo-period-windows-path slo/windows \
        --default-slo-period 1d \
        --out "$1" >/dev/null
}

case "${1:-}" in
    --check)
        mkdir -p target
        generate target/prometheusrule-slo.check.yaml
        if ! diff -u <(tr -d '\r' < "$RULES_FILE") <(tr -d '\r' < target/prometheusrule-slo.check.yaml); then
            echo "SLO rules out of date: run scripts/gen-slo.sh" >&2
            exit 1
        fi ;;
    "")
        generate "$RULES_FILE"
        echo "generated $RULES_FILE" ;;
    *)
        echo "usage: scripts/gen-slo.sh [--check]" >&2
        exit 2 ;;
esac
