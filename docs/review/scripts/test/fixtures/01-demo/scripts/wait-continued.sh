#!/usr/bin/env bash
set -euo pipefail
for i in $(seq 1 30); do curl -sf http://x/ && break; sleep 2; done
[ "$(curl -s http://x/)" = UP ] \
    || { echo down >&2; exit 1; }
