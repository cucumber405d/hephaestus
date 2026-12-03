# 20 — архитектура

## Что поверх чего

20 не меняет код: это сервисы 19 (Gateway → Ordering → Inventory, образы `sha-fed4fcf`) в своём namespace
`hephaestus-20` под Istio Ambient, но выпускаются они не Deployment, а **Argo Rollouts**. Платформа даёт три вещи:
Istio (waypoint — источник метрик и исполнитель весов), **Prometheus + Alertmanager** (kube-prometheus-stack,
урезанный для kind) и **Argo Rollouts** с плагином Gateway API.

```
k6 / клиент ─> Envoy Gateway ─> Gateway ─> Ordering (Rollout blue-green: ordering | ordering-preview)
                                             │
                                             ▼  Service inventory (parentRef маршрута)
                                    waypoint ── HTTPRoute inventory: inventory-stable 90 / inventory-canary 10
                                      │  метрики 15020          ▲ веса ставит плагин Gateway API Argo Rollouts
                                      ▼                          │
                                  Prometheus ── AnalysisTemplate canary-sli ── Argo Rollouts (Rollout inventory)
                                      │  PrometheusRule (Sloth)
                                      ▼
                                  Alertmanager ── AlertmanagerConfig ──> alert-sink (вебхук, лог)
```

## Canary Inventory

- `Rollout inventory` (3 пода) вместо двух Deployment v1/v2 из 19. Три Service: `inventory` — то, что вызывают
  клиенты (выбирает все поды, parentRef маршрута), `inventory-stable` и `inventory-canary` — бэкенды маршрута;
  к их селекторам Argo Rollouts дописывает `rollouts-pod-template-hash` стабильного и нового ReplicaSet.
- Шаги: вес 10 % → пауза 3 мин → анализ → 30 % → пауза → анализ → 60 % → пауза → анализ → 100 %. Окно анализа —
  последние 2 мин паузы: первая минута — прогрев свежего JVM (загрузка классов, JIT, пул соединений), его медленные
  первые запросы одни поднимали p99 выше 500 мс и прерывали хороший релиз (555 мс при 103 запросах и 0 ошибок).
- Вес — это `HTTPRoute inventory` (GAMMA: parentRef — Service), его исполняет waypoint. Плагин
  `argoproj-labs/gatewayAPI` меняет только `backendRefs[].weight`; Argo CD это поле игнорирует
  (`ignoreDifferences` + `RespectIgnoreDifferences`), иначе selfHeal возвращал бы 100/0 посреди релиза.
- В маршруте нет таймаутов и ретраев (режим `plain` 19, Ordering в режиме `none`): ошибки canary доходят до
  клиента и до SLI, ничто их не прячет.

## Анализ

`AnalysisTemplate canary-sli` — три запроса к Prometheus по метрикам waypoint с
`destination_service_name="inventory-canary"` (waypoint подписывает запрос Service-бэкендом, который выбрал
маршрут, а не parentRef — это проверяет e2e):

| Метрика | Условие успеха | Нет данных |
|---|---|---|
| запросов за 2 мин | ≥ 50 | `or vector(0)` → 0 → провал |
| доля 5xx за 2 мин | < 1 % | NaN → провал |
| p99 за 2 мин | < 500 мс | NaN → провал |

`count: 1`, `failureLimit: 0`, `consecutiveErrorLimit: 0`: одно плохое измерение или недоступный Prometheus —
и релиз прерывается, трафик возвращается на stable, новые поды гасятся через 30 с.

## Blue-green Ordering

`Rollout ordering`: новый ReplicaSet поднимается целиком за `ordering-preview`, `prePromotionAnalysis` —
**Job** (`AnalysisTemplate preview-smoke`): 10 читающих `GET /api/orders/availability/BULK-01` через preview, любой
не-200 — провал. Метрический анализ preview невозможен: на нём нет пользовательского трафика. После успеха
`ordering` (active) переключается целиком; старый ReplicaSet живёт ещё 30 с для мгновенного отката. Плагин Gateway
API blue-green не поддерживает — здесь работают только Service.

## SLO и алерты

- `slo/inventory.sloth.yaml` — SLO доступности Inventory 99,5 % (ошибка — 5xx, по всем трём Service), период
  **1 день** вместо 30: учение должно сжечь бюджет за минуты, а не за часы.
- `slo/windows/windows-1d.yaml` — окна multi-window multi-burn-rate, ужатые так, что burn rate те же, что у
  Google SRE для 30 дней: page 14,4 (5 мин / 1 мин) и 6 (12 / 3), ticket 3 (48 / 10) и 1 (144 / 30).
- `scripts/gen-slo.sh` — Sloth v0.16.0 в Docker → `k8s/observability/prometheusrule-slo.yaml` (recording rules
  `slo:sli_error:ratio_rate<окно>` + алерт `InventoryAvailability` с `sloth_severity=page|ticket`). Файл
  генерируемый и закоммиченный; `--check` в CI сверяет его с исходником.
- `AlertmanagerConfig inventory-slo` (метка `hephaestus.io/alerts`) — алерты с `sloth_service=inventory` вебхуком
  в `alert-sink`, firing и resolved. Alertmanager вне mesh, поэтому у `alert-sink` край PERMISSIVE.

## Внутренний цикл

`skaffold.yaml`: Inventory собирается Jib из исходников 19 (`scripts/skaffold-build.sh`), Skaffold сам загружает
образ в kind и подставляет тег и в Rollout (`resourceSelector`). Профиль `dev` — overlay `k8s/overlays/dev` без
шагов canary: новый образ заменяет поды сразу, без пауз и анализа. Для разработки, не для релиза.
