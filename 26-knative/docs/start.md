# 26 — запуск

## Что нужно

JDK 25, Docker, curl; для кластера — kind, kubectl, helm. Команды — из корня репозитория, в Git Bash.

## Функция без кластера

```bash
./mvnw -f 26-knative/pom.xml verify      # ~1 мин: 10 тестов forge-inspector
```

## kind: Knative, каталоги, события

Argo CD читает GitHub — ветка должна быть запушена.

```bash
platform/down.sh                                 # если кластер был с другим профилем
platform/bootstrap.sh knative <ветка>            # ~15–20 мин: Knative Operator, Serving, Eventing
26-knative/scripts/deploy-local.sh               # ~3–6 мин: образ функции в kind, все Knative Service Ready
26-knative/scripts/e2e.sh                        # ~8–12 мин → E2E OK
26-knative/scripts/cold-start.sh [N]             # ~20–30 мин → 26-knative/target/cold-start/<время>/results.md
```

Каталог из нуля (первый запрос — холодный старт, следующий — тёплый):

```bash
curl -w ' %{time_total}s\n' -H 'Host: catalog-native.hephaestus-26.knative.localtest.me' http://127.0.0.1/api/categories
kubectl -n hephaestus-26 get pods -w             # под появляется на запрос и уходит ~40 с после последнего
```

Ревизии (вне Argo CD, их применяют скрипты): `kubectl -n hephaestus-26 apply -f 26-knative/revisions/v1.yaml`,
затем `v2.yaml` — 80/20 и тег-маршрут `candidate-catalog-rev.hephaestus-26.knative.localtest.me`.

Имена ресурсов — полные (`services.serving.knative.dev`): короткие `ksvc`/`service` неоднозначны, пока кэш
discovery kubectl не знает новых CRD (урок 25).
