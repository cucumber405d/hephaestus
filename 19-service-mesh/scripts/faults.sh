#!/usr/bin/env bash
# Faults of Inventory pods through their management port, as the drill service account (the only one L4 lets in).
#   scripts/faults.sh all <errorRate> <delayMs>         every Inventory pod
#   scripts/faults.sh one <v1|v2> <errorRate> <delayMs> the first pod of that version (prints its IP)
#   scripts/faults.sh reset                              every pod back to normal (idempotent)
#   scripts/faults.sh show                               current settings per pod
set -euo pipefail
cd "$(dirname "$0")/.."   # 19-service-mesh
source scripts/lib.sh
probe drill >/dev/null

case "${1:-}" in
    all)
        for ip in $(inventory_ips); do faults_on "$ip" "$2" "$3"; done
        ok "all Inventory pods: errorRate $2, delay $3 ms" ;;
    one)
        ip=$(inventory_ips "$2" | sed -n 1p)
        [ -n "$ip" ] || fail "no $2 pod"
        faults_on "$ip" "$3" "$4"
        echo "$ip" ;;
    reset)
        faults_reset_all
        ok "faults reset on every Inventory pod" ;;
    show)
        for ip in $(inventory_ips); do echo "$ip $(as drill "curl -s http://$ip:8081/actuator/faults")"; done ;;
    *)
        echo "usage: faults.sh all <rate> <delayMs> | one <v1|v2> <rate> <delayMs> | reset | show" >&2
        exit 2 ;;
esac
