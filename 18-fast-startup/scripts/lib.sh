#!/usr/bin/env bash
# Shared helpers of the 18 scripts (sourced, not run). Expects to be sourced from 18-fast-startup.
PROJECT=hephaestus-18
NETWORK="${PROJECT}_default"
VARIANTS_ALL="jvm aot aot-spring native"
# the load generator (k6), pinned: the scripts parse its summary formats (the numbers in docs were taken with 2.4.0)
LOAD_IMAGE="${LOAD_IMAGE:-grafana/k6:${K6_VERSION:-2.4.0}}"

# Git Bash: MSYS_NO_PATHCONV keeps container paths (/app, /tmp) from becoming C:/...
compose() { MSYS_NO_PATHCONV=1 docker compose -f compose.yaml -p "$PROJECT" "$@"; }
dock() { MSYS_NO_PATHCONV=1 docker "$@"; }
# the status code, 000 when curl itself failed (never an exit under set -e)
code() { curl -s -o /dev/null -w '%{http_code}' "$@" || true; }
now_ms() { date +%s%3N; }
# options of a variant's container: the database of the Compose stack, 2 CPUs, a memory limit
run_opts() {
    # --memory-swap equal to --memory: no swap, as under kubelet (Docker would otherwise add as much swap again)
    echo "--network $NETWORK --cpus 2 --memory ${MEMORY:-512m} --memory-swap ${MEMORY:-512m} \
-e SPRING_DATASOURCE_URL=jdbc:postgresql://postgres:5432/catalog \
-e SPRING_DATASOURCE_USERNAME=catalog -e SPRING_DATASOURCE_PASSWORD=catalog -e PORT=8080"
}
# rss_mib <container>: its memory usage in MiB (docker stats: "123.4MiB / 512MiB"); no bc in Git Bash
rss_mib() {
    dock stats --no-stream --format '{{.MemUsage}}' "$1" | tr -d '\r' | awk '{print $1}' | python3 -c '
import re,sys
v=sys.stdin.read().strip()
m=re.match(r"([\d.]+)\s*([KMG]i?B)",v)
f={"KiB":1/1024,"MiB":1,"GiB":1024,"KB":1/1024,"MB":1,"GB":1024}
print(round(float(m.group(1))*f[m.group(2)],1) if m else "")' | tr -d '\r'
}
# a fresh PostgreSQL of the Compose stack (the catalog runs separately, with docker run)
fresh_db() {
    compose down -v > /dev/null 2>&1 || true
    compose up -d --wait postgres > /dev/null
}
# a host directory as Docker Desktop on Windows expects it (C:/...); plain path elsewhere
host_path() { (cd "$1" && { pwd -W 2> /dev/null || pwd; }); }
# k6 against http://<host>:8080 inside the Compose network; extra arguments go to "k6 run"
load() {
    local host="$1"
    shift
    dock run --rm --network "$NETWORK" -v "$(host_path scripts):/scripts:ro" -e BASE="http://$host:8080" \
        "$LOAD_IMAGE" run --quiet "$@" /scripts/load.js
}
