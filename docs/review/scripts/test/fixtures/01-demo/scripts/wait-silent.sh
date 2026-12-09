#!/usr/bin/env bash
set -euo pipefail
for i in $(seq 1 30); do curl -sf http://x/health && break; sleep 2; done
echo "continuing"
