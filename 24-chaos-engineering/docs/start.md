# 24 — запуск

## Что нужно

JDK 25, Docker, curl, python3; для кластера — kind, kubectl, helm. Команды — из корня репозитория, в Git Bash.

## Сборка и быстрая проверка копии 08

```bash
./mvnw -f 24-chaos-engineering/pom.xml verify          # ~4 мин: тесты копии 08 (IT с Testcontainers и Toxiproxy)
24-chaos-engineering/scripts/compose-smoke.sh           # ~5 мин со сборкой образов → SMOKE OK
24-chaos-engineering/scripts/test/experiments-check.sh  # каждый эксперимент в пределах hephaestus-24
24-chaos-engineering/scripts/test/drill-fixture.sh
```

## kind, Chaos Mesh и эксперименты

Argo CD читает GitHub — ветка должна быть запушена.

```bash
platform/down.sh                                        # если кластер был с другим профилем
platform/bootstrap.sh chaos <ветка>                     # ~10 мин; Chaos Mesh ставится ещё несколько минут
24-chaos-engineering/scripts/capability.sh              # ~4 мин: какие виды сбоев работают на этом ядре → chaos/capability.txt
24-chaos-engineering/scripts/deploy-local.sh            # ~8–12 мин → http://chaos.localtest.me/api/supply/r4j/ANVIL-01
24-chaos-engineering/scripts/chaos.sh E1                # один эксперимент, ~2–4 мин (E1…E7, W)
24-chaos-engineering/scripts/drills.sh                  # все, ~30–40 мин → 24-chaos-engineering/target/drills/<время>/results.md
```

Chaos Dashboard (без логина, только локально):

```bash
kubectl -n chaos-mesh port-forward svc/chaos-dashboard 2333   # http://localhost:2333
```

Эксперимент, оставшийся после прерванного скрипта, удаляется так (скрипты делают это сами):

```bash
kubectl -n hephaestus-24 get networkchaos,podchaos,httpchaos,stresschaos,dnschaos,timechaos,workflow
kubectl -n hephaestus-24 annotate <kind>/<name> chaos-mesh.chaos-mesh.org/cleanFinalizer=forced
```
