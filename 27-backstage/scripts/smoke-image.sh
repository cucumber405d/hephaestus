#!/usr/bin/env bash
# The portal image against a throwaway PostgreSQL in Docker: /healthcheck answers 200, the catalog API answers.
#   27-backstage/scripts/smoke-image.sh        (~1-2 min; after build-image.sh)
set -uo pipefail
net=hephaestus-27-smoke
cleanup() { docker rm -f bs-smoke bs-smoke-db >/dev/null 2>&1; docker network rm "$net" >/dev/null 2>&1; }
cleanup; trap cleanup EXIT
docker network create "$net" >/dev/null
docker run -d --name bs-smoke-db --network "$net" -e POSTGRES_PASSWORD=smoke postgres:17 >/dev/null
sleep 5
docker run -d --name bs-smoke --network "$net" -p 17007:7007 \
    -e POSTGRES_HOST=bs-smoke-db -e POSTGRES_PORT=5432 -e POSTGRES_USER=postgres -e POSTGRES_PASSWORD=smoke \
    hephaestus/backstage:local >/dev/null
for _ in $(seq 1 90); do
    code=$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:17007/healthcheck || true)
    [ "$code" = 200 ] && break
    sleep 2
done
echo "healthcheck: $code"
echo "catalog: $(curl -s -o /dev/null -w '%{http_code}' 'http://127.0.0.1:17007/api/catalog/entities?filter=kind=group')"
docker logs bs-smoke 2>&1 | grep -iE "error|warn" | grep -v "ExperimentalWarning" | tail -15
[ "$code" = 200 ] && echo "SMOKE OK" || { docker logs bs-smoke 2>&1 | tail -40; echo "SMOKE FAIL"; exit 1; }
