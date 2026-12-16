#!/usr/bin/env bash
# The portal must survive a database that comes up late (CI: the CNPG primary is ready after the portal pod starts).
# The database host resolves but refuses connections for 75 s; the container restarts on failure, as a pod does.
# Expected: the backend exits when its startup fails, restarts, and readiness answers 200 once PostgreSQL is up.
#   27-backstage/scripts/test/db-late.sh        (~3 min; after build-image.sh)
set -uo pipefail
net=hephaestus-27-db-late
cleanup() { docker rm -f bs-late bs-late-db >/dev/null 2>&1; docker network rm "$net" >/dev/null 2>&1; }
cleanup; trap cleanup EXIT
docker network create "$net" >/dev/null
# a host that resolves but has nothing on 5432: connect ECONNREFUSED, as a Service without endpoints
docker run -d --name bs-late-db --network "$net" busybox:1.37 sleep 3600 >/dev/null
docker run -d --name bs-late --network "$net" --restart on-failure -p 17009:7007 \
    -e POSTGRES_HOST=bs-late-db -e POSTGRES_PORT=5432 -e POSTGRES_USER=postgres -e POSTGRES_PASSWORD=late \
    hephaestus/backstage:local >/dev/null
sleep 75
docker rm -f bs-late-db >/dev/null
docker run -d --name bs-late-db --network "$net" -e POSTGRES_PASSWORD=late postgres:17 >/dev/null
echo "database up after 75 s"
code=000
for _ in $(seq 1 60); do
    code=$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:17009/.backstage/health/v1/readiness || true)
    [ "$code" = 200 ] && break
    sleep 3
done
restarts=$(docker inspect -f '{{.RestartCount}}' bs-late)
echo "readiness: $code, restarts: $restarts"
docker logs bs-late 2>&1 | grep -E 'BackendStartupError|exiting|Plugin initialization complete' | cut -c1-160 | tail -5
[ "$code" = 200 ] && echo "DB-LATE OK" || { echo "DB-LATE FAIL"; exit 1; }
