# 23 — запуск

## Что нужно

JDK 25, Docker, curl, python3; для кластера — kind, kubectl, helm. Maven — через `./mvnw` в корне. Команды — из
корня репозитория, в Git Bash.

## Сборка и тесты

```bash
./mvnw -f 23-feature-flags/pom.xml verify        # ~4 мин: unit-тесты и FlagdIT против настоящего flagd (Docker)
23-feature-flags/scripts/test/check-flags-fixture.sh
23-feature-flags/scripts/test/drill-fixture.sh
python3 23-feature-flags/scripts/check-flags.py 23-feature-flags/flags/flags.json
```

## Docker Compose

```bash
23-feature-flags/scripts/compose-e2e.sh          # ~6–9 мин со сборкой образов (SKIP_BUILD=true — без), E2E OK
cd 23-feature-flags && ../mvnw -f pom.xml package jib:dockerBuild -DskipTests && docker compose -p hephaestus-23 up -d
scripts/flags.sh show
scripts/flags.sh set order-stock-precheck 50      # 0..100
scripts/flags.sh set order-intake off             # kill switch, через ~1 с 503
scripts/flags.sh set max-order-lines-wholesale 30
scripts/flags.sh reset                            # назад к flags/flags.json
curl -i -H 'Content-Type: application/json' -H 'X-Customer-Id: c-7' \
  -d '{"lines":[{"sku":"ANVIL-01","quantity":1}]}' http://localhost:23080/api/orders   # смотрите X-Stock-Precheck
docker compose -p hephaestus-23 down -v
```

Том `flags` — живое состояние флагов: рестарты его не трогают, `down -v` или `flags.sh reset` возвращают файл из git.

## Учение RPC против in-process

```bash
SKIP_BUILD=true 23-feature-flags/scripts/drill.sh   # ~7–9 мин → 23-feature-flags/target/drills/<время>/results.md
```

## kind и Argo CD (профиль `flags`)

Argo CD читает GitHub, поэтому ветка должна быть запушена.

```bash
platform/down.sh                                    # если кластер был с другим профилем
platform/bootstrap.sh flags <ветка>                 # ~10 мин
23-feature-flags/scripts/deploy-local.sh            # ~8–12 мин: jib → kind load → ждёт Argo CD; http://flags.localtest.me
23-feature-flags/scripts/live.sh                    # ~10–15 мин: 0 → 10 → 50 → 100 %, kill switch, hard refresh → LIVE OK
23-feature-flags/scripts/flags.sh --kube set order-intake off   # руками; эффект через ~1–2 мин
```
