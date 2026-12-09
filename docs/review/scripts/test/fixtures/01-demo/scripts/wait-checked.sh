#!/usr/bin/env bash
set -euo pipefail
for i in $(seq 1 30); do curl -sf http://x/health && break; sleep 2; done
curl -sf http://x/health || { echo "not up" >&2; exit 1; }
