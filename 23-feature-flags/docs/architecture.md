# 23 — как устроено

## Флаги в Ordering (гексагонально)

```
OrdersController ── X-Customer-Id / X-Customer-Segment → Customer (нет заголовков → anonymous / retail)
   │  X-Stock-Precheck: on|off в каждом ответе POST (и на 409/503)
   ▼
OrderService.place(customer, lines, key)
   1. flags.orderIntakeOpen(customer)   → нет: IntakePausedException → 503 intake-paused, Retry-After: 5
   2. лимит строк = min(flags.maxOrderLines(customer), Order.MAX_LINES = 50) → 400
   3. идемпотентность, затем flags.stockPrecheck(customer) → GET остатков, все нехватки → 409 insufficient-stock + skus
   4. резерв в Inventory
   │
   ▼  порт FeatureFlags (application/port/out)
OpenFeatureFlags (adapter/out/flags) ── Client домена "ordering", контекст = targetingKey + segment
   │  FlagMetricsHook → Micrometer feature_flag.evaluations{key, variant, reason}
   ▼
FlagdProvider: in-process (sync с flagd:8015, вычисление локально) | rpc (gRPC flagd:8013 на каждое вычисление)
```

Домен и сервис не знают об OpenFeature (`HexagonalArchitectureTest`). Значения по умолчанию в адаптере — безопасные:
приём открыт, precheck выключен, 20 строк. `setProvider` без ожидания: Ordering стартует и без flagd.

## Флаги как код

`flags/flags.json` — формат flagd: варианты, `defaultVariant`, `targeting` (`fractional` по `targetingKey` — липкое
деление по хэшу `ключ флага + клиент`; `if` по `segment`), `metadata` (owner, kind, review-by).
`scripts/check-flags.py` — свои правила вместо схемы flagd: один тип вариантов, существующие варианты, веса = 100,
владелец и вид, дата пересмотра не прошла, release/experiment не бывают «permanent».

## Доставка флагов

| Где | Как файл попадает к flagd | Как переключить |
|---|---|---|
| Compose | `flags-init` один раз засевает именованный том `flags` (bind mount с Windows не доносит события файла) | `flags.sh set …` → `docker compose cp` в том |
| kind | ConfigMap `feature-flags` из `flags/kustomization.yaml` (без хэша) смонтирован в `/flags` | `flags.sh --kube set …` → merge-патч `data` |

Argo CD: Application `feature-flags` с `ignoreDifferences` на `/data` этого ConfigMap и
`RespectIgnoreDifferences=true` — первую версию флагов даёт git, дальше selfHeal правку не откатывает. Профиль
`flags` направляет Application на `k8s/overlays/local` (образы `:jib` из kind), профиль `full` — на `k8s/`
(образы из GHCR после публикации на main).

`enableServiceLinks: false` у flagd и Ordering: Service `flagd` иначе подставляет `FLAGD_PORT=tcp://<ip>:8013`,
а flagd и Java-провайдер читают `FLAGD_*` как свои настройки (flagd падал «invalid port value»).

## Скрипты

| Скрипт | Что |
|---|---|
| `compose-e2e.sh` | Compose: API 06, precheck 100/0 %, лимит строк, kill switch, Ordering без flagd и возврат flagd |
| `flags.sh [--kube]` | show / set / reset флагов в томе или ConfigMap, с проверкой `check-flags.py` |
| `deploy-local.sh` | jib → kind load → ждёт ресурсы Argo CD, базы, миграции → пересоздаёт поды → ingress |
| `live.sh` + `load.js` + `live_check.py` | раскатка 0 → 10 → 50 → 100 % под k6, kill switch, hard refresh |
| `drill.sh` + `drill_report.py` | in-process против RPC, flagd работает / остановлен |
