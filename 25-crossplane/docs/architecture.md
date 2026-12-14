# 25 — как устроено

## Роли и доставка

```
платформенная команда                         продуктовая команда
  25-crossplane/apis  (XRD + Composition)        25-crossplane/team  (App catalog)
        │ Application platform-apis (волна 0)          │ Application crossplane-team (волна 1)
        ▼                                              ▼
  API-сервер: CRD Database, App  ◄──── App catalog в namespace hephaestus-25
                                              │ Crossplane (crossplane-system) сравнивает
                                              ▼ желаемое с наблюдаемым и применяет разницу
        Database catalog ──► CNPG Cluster catalog-db ──► Secret catalog-db-app, Service catalog-db-rw
        Job catalog-migrate-<hash образа>  (Flyway, после Ready базы)
        Deployment catalog                 (после успешной миграции)
        Service catalog, HTTPRoute catalog ──► Gateway platform ──► http://crossplane.localtest.me
```

Компонент платформы `crossplane` (волна −2): Helm-чарт Crossplane 2.5.0 в `crossplane-system`. Компонент
`crossplane-functions` (волна −1): пакеты функций `function-go-templating` и `function-auto-ready` и ClusterRole
`crossplane-compose-platform` с меткой `rbac.crossplane.io/aggregate-to-crossplane: "true"` — без неё Crossplane не
может создавать CNPG `Cluster`, Deployment, Job, Service и HTTPRoute, и XR просто никогда не станет Ready.
Профиль `crossplane` = minimal + эти компоненты + два Application.

## Два API

| | `Database` | `App` |
|---|---|---|
| Spec | `size: small\|medium`, `postgresVersion: "16"\|"17"` (по умолчанию 17) | `image`, `replicas` 1–5, `host`, `port` (8080), `database.size` |
| Валидация до композиции | enum; CEL: `medium` только с 17 | диапазон реплик, обязательные поля |
| Собирает | CNPG `Cluster <имя>-db` (1 или 2 инстанса, 1 или 2 Gi) | вложенная `Database`, Job миграций, Deployment, Service, HTTPRoute |
| Status | `secretName <имя>-db-app`, `host <имя>-db-rw` | `url`, `databaseSecret` |

XRD — `apiextensions.crossplane.io/v2`, `scope: Namespaced`: XR живёт в namespace команды, его ресурсы — там же.
Claims не нужны (см. learning-notes).

## Композиция — функция, которая вызывается снова и снова

Композиция — конвейер функций (`mode: Pipeline`). На каждом цикле Crossplane передаёт функциям наблюдаемое
состояние (XR и уже созданные ресурсы), функции возвращают желаемое; Crossplane применяет разницу (server-side apply)
и удаляет то, что исчезло из желаемого. Поэтому порядок задаётся данными, а не волнами:

1. Всегда: `Database`, Service, HTTPRoute.
2. Job миграции — только когда у наблюдаемой `Database` есть `status.secretName` и она Ready.
3. Deployment — только когда наблюдаемый Job с тем же именем имеет `status.succeeded >= 1`.

Имя Job содержит 8 символов sha256 образа: новый образ — новый Job (шаблон Job менять нельзя), и Deployment ждёт его.
Готовность каждого ресурса задаёт аннотация `gotemplating.fn.crossplane.io/ready` из наблюдаемого состояния (у Job и
Deployment нет условия Ready); `function-auto-ready` делает XR Ready, когда готовы все.

Дрейф: Crossplane повторяет цикл (по событиям и периодически) — удалённый руками Deployment появляется снова, ручная
правка `replicas` откатывается к `spec.replicas` App.

## Проверки

| Где | Что |
|---|---|
| `scripts/test/render-check.sh` | `crossplane composition render` каждого случая `test/render/<случай>/` (xr, при необходимости observed и своя composition) и сравнение нормализованного вывода (`render_normalize.py`) с `expected.yaml`. Случаи: Database small/medium; App fresh (только база, Service, HTTPRoute), db-ready (+ Job), migrated (+ Deployment); `database-pt` — та же Database на patch-and-transform |
| `scripts/e2e.sh` | на kind: XRD Established; App catalog Ready и `GET /api/categories` 200; второе App: Ready, `replicas: 2`, удалённый Deployment вернулся; Database `size: huge` и `medium` + 16 отклонены `--dry-run=server`; удаление App убирает Cluster, Deployment и поды |
| CI `25-crossplane.yml` | checks (биты, render, kustomize, рендер платформы) → e2e-kind (bootstrap `crossplane`, `e2e.sh`) |
