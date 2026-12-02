# 19 — архитектура

## Путь запроса

```mermaid
flowchart LR
    C[клиент] --> EG[Envoy Gateway<br/>envoy-gateway-system<br/>вне mesh]
    EG -- plaintext<br/>PERMISSIVE --> G[Spring Cloud Gateway]
    G -- HBONE mTLS --> W[waypoint<br/>L7: маршрут, веса,<br/>таймаут, ретраи,<br/>outlier, AuthZ L7]
    W -- HBONE --> O[Ordering]
    O -- HBONE mTLS --> W
    W -- HBONE mTLS --> I1[Inventory v1 · под 1]
    W --> I2[Inventory v1 · под 2]
    W --> I3[Inventory v2]
    O -- HBONE --> DB[(PostgreSQL<br/>PERMISSIVE для CNPG)]
```

На каждом узле ztunnel перехватывает трафик подов namespace `hephaestus-19` (метка `istio.io/dataplane-mode:
ambient`) и заворачивает его в HBONE — HTTP CONNECT поверх mTLS с SPIFFE-идентичностью
`cluster.local/ns/hephaestus-19/sa/<сервис-аккаунт>`. Вызовы **к Service** идут через waypoint
(`istio.io/use-waypoint: waypoint`) — там L7; вызовы **прямо на IP пода** waypoint обходят и встречают только
ztunnel. Приложения об этом не знают: тот же образ, `http://inventory`, никаких сертификатов.

## Политики

| Ресурс | API | Где действует | Что делает |
|---|---|---|---|
| `PeerAuthentication default` | Istio | ztunnel | STRICT: в namespace только mTLS |
| `PeerAuthentication *-edge` | Istio | ztunnel | PERMISSIVE для Gateway (вход) и подов PostgreSQL (оператор CNPG) — край mesh |
| `AuthorizationPolicy inventory-l7` | Istio, `targetRefs` Service | waypoint | остатки читают Ordering и Gateway; `POST /api/reservations` — только Ordering |
| `AuthorizationPolicy inventory-l4` | Istio, `selector` | ztunnel | порт 8080 — только от waypoint; порт 8081 (актуатор, сбои) — только от `drill` |
| `HTTPRoute inventory` | Gateway API, `parentRef` Service | waypoint | веса v1/v2; в режиме resilient — `timeouts` и `retry` |
| `DestinationRule inventory-v*` | Istio | waypoint | outlier detection (сценарий 2) |

Почему L4 пускает в порт приложения только waypoint: waypoint **не выдаёт себя за клиента**, ztunnel перед
Inventory видит идентичность waypoint. Поэтому «кто и что» решает L7, а L4 гарантирует, что в обход waypoint никто
не пройдёт. Там, где waypoint нет (порт управления, прямо на под), L4 видит настоящего клиента — и этого достаточно.

## Режимы устойчивости

| | mesh `plain` (только веса) | mesh `resilient` (таймаут 3 с, попытка 1 с, 2 ретрая на 503) |
|---|---|---|
| приложение `none` (одна попытка, 4 с) | никто не защищает | защищает waypoint |
| приложение `r4j` (3 попытки по 1 с, backoff с jitter, circuit breaker) | защищает код | оба — риск шторма ретраев |

Числа одинаковые нарочно: сравниваются механизмы, а не настройки. Таймаут Ordering в режиме `none` (4 с) больше
общего таймаута маршрута (3 с) — иначе приложение сдалось бы, пока mesh ещё повторяет.

## Сбои и счётчики

- `POST :8081/actuator/faults {"errorRate":0.3,"delayMs":0}` — на конкретном поде; ответ 503
  `…/problems/injected-fault`; актуатор не затрагивается. Порт 8081 не входит ни в один Service.
- `inventory_reservations_received_total{version}` — каждая дошедшая попытка резерва, до решения о сбое: ретраи
  любого слоя видны поштучно. `X-Inventory-Version` — версия пода в каждом ответе.
- Waypoint: `upstream_rq_retry`, `outlier_detection.ejections_enforced_total` по кластерам Inventory. Istio по
  умолчанию их не выставляет — включены аннотацией `proxy.istio.io/config` (`proxyStatsMatcher`) через
  `spec.infrastructure` ресурса Gateway.

## Платформа

Компонент `istio` (Argo CD): чарты `base` (CRD), `istiod` и `cni` с `profile: ambient`, `ztunnel`, версия 1.30.4.
CRD Gateway API ставит Envoy Gateway (v1.5.1, экспериментальный канал — в нём поле `retry`); Istio 1.30 требует
именно 1.5.x. Профили: `mesh` (вход, CNPG, Istio — для CI и лёгкого ноутбука) и `full` (+ Istio). Приложение
`service-mesh` включается флагом `serviceMesh` после публикации образов.
