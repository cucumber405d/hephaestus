# 25 — запуск

## Что нужно

Docker, curl, python3; для кластера — kind, kubectl, helm. Java не нужна: в 25 нет кода, только API платформы.
Команды — из корня репозитория, в Git Bash.

## Без кластера: композиции

```bash
25-crossplane/scripts/test/render-check.sh     # ~1–2 мин в первый раз (CLI и образы функций) → RENDER OK
```

`scripts/tools.sh` скачивает CLI `crossplane` нужной версии в `25-crossplane/target/bin`; функции композиций
запускаются в Docker. Вывод каждого случая — `25-crossplane/target/render-<случай>.yaml`.

## kind: платформа, API и заказ команды

Argo CD читает GitHub — ветка должна быть запушена.

```bash
platform/down.sh                                 # если кластер был с другим профилем
platform/bootstrap.sh crossplane <ветка>         # ~10–15 мин: Crossplane, функции, API, App каталога
25-crossplane/scripts/e2e.sh                     # ~3–8 мин на прогретом кластере → E2E OK
curl -H 'Host: crossplane.localtest.me' http://127.0.0.1/api/categories
```

Посмотреть, что собрал Crossplane:

```bash
kubectl -n hephaestus-25 get apps.platform.hephaestus.ibikus.de,databases.platform.hephaestus.ibikus.de
kubectl -n hephaestus-25 get cluster.postgresql.cnpg.io,job,deployment,service,httproute
"$(25-crossplane/scripts/tools.sh | sed 's|^|25-crossplane/|')" resource trace -n hephaestus-25 apps.platform.hephaestus.ibikus.de catalog   # дерево App → ресурсы
```

Полные имена ресурсов — не прихоть: короткое `app` занято Argo CD `Application`, и kubectl со старым кэшем
discovery находит не тот ресурс (см. learning-notes).
