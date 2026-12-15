# 26 — как устроено

## Запрос к спящему сервису

```
curl Host: catalog-native.hephaestus-26.knative.localtest.me
  │  host-порт 80 → NodePort 30080
  ▼
Envoy Gateway "platform" (общий для всех подпроектов)
  │  HTTPRoute, созданный net-gateway-api из Knative Route
  ▼
подов 0 → activator (knative-serving) держит запрос, сообщает autoscaler'у
  │  autoscaler (KPA) → Deployment ревизии 0 → 1
  ▼
под ревизии: queue-proxy (:8012) ─► контейнер каталога (:8080)
  │  queue-proxy опрашивает readiness, считает запросы в полёте
  ▼
ответ; дальше трафик идёт мимо activator, пока под жив
```

Без запросов ~40 с (stable-window 20 с + scale-to-zero-grace-period 20 с, укорочены для учебных прогонов) — снова
ноль подов. Автоскейлер считает **запросы в полёте** (target 10 на под), а не запросы в секунду: 50 соединений
fortio — 7 подов; 40 циклов curl из Git Bash — 1 под (процесс на запрос, против ответа за 5 мс в полёте почти ничего).

## Платформа

- `knative-operator` (Helm, волна −2): оператор, чарт v1.24.0 — последний в Helm-индексе (релиз на GitHub — v1.24.2).
- `knative` (волна −1): `KnativeServing` (ingress gateway-api, домен `knative.localtest.me`, окна автоскейлера),
  `KnativeEventing` (MT broker на InMemoryChannel), Gateway `knative-local` для cluster-local трафика (свой класс и
  ClusterIP: EnvoyProxy платформы прибивает NodePort 30080 каждому Gateway своего класса), Service
  `knative-external` — через него Knative проверяет общий Gateway (иначе он стучится на IP узла kind и маршрут
  никогда не Ready).
- `knative-apps` (волна 1): `26-knative/k8s` (GHCR) или `k8s/overlays/local` (профиль `knative`, образ функции
  `dev.local/...` — реестр, который Knative не превращает в digest).

## Ресурсы 26

| Ресурс | Что |
|---|---|
| `catalog-{jvm,aot,aot-spring,native}` | Knative Service на образах 18; min-scale 0, target 10; общий CNPG `kn-db` |
| `forge-inspector` | функция, `cluster-local`; min-scale 0 |
| Broker `default` | MTChannelBasedBroker, InMemoryChannel |
| PingSource `forge-ping` | раз в 10 мин; тип события задаёт Knative (`dev.knative.sources.ping`) |
| Trigger `inspection`, `maintenance` | фильтр по типу → `forge-inspector` |
| `revisions/v1.yaml`, `v2.yaml` | `catalog-rev` (JVM-образ): v1 100 % → v1 80 / v2 20 + тег `candidate`; вне Argo CD |

Отличия от Deployment в 18 — только то, что требует Knative: нет `PORT` (его задаёт Knative), порт без имени,
securityContext на контейнере, без startupProbe (Knative 1.24 выбрасывает её порт; readiness queue-proxy опрашивает
с первой секунды).

## Событие до функции

```
PingSource / e2e ─POST─► broker-ingress ─► InMemoryChannel ─► broker-filter ─(Trigger: type)─► forge-inspector
```

Ответ подписчика с телом брокер считает **ответным событием** и отправляет обратно в брокер; текст вместо
CloudEvent — 502, и вся цепочка до ingress отвечает 500. Поэтому функция на принятое событие отвечает 202 без тела.

## Функция

`Inspector` (без HTTP: тип → 202/400 и строка лога) и `InspectorServer` (HTTP-сервер JDK на виртуальных потоках,
`HttpMessageFactory` CloudEvents SDK: binary и structured mode; имена заголовков — в нижний регистр, JDK пишет
`Ce-id`). `Main`: порт из `PORT`. Образ — Jib, `eclipse-temurin:25-jre`, пользователь 1000.
