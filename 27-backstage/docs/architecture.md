# 27 — как устроено

## Портал на платформе

```
http://backstage.localtest.me ─► Gateway platform ─► HTTPRoute backstage (namespace backstage)
  ─► Deployment backstage (официальный Helm-чарт, наш образ) ─► PostgreSQL bs-db (CNPG)
       плагины backend: catalog, scaffolder (+ GitHub), techdocs (mkdocs в образе), kubernetes, auth guest, search
```

- Application `backstage-base` (база, маршрут, ServiceAccount и read-only ClusterRole для плагина Kubernetes) и
  Application `backstage` (чарт) — **в одной волне**: маршрут ссылается на сервис чарта, в более ранней волне он
  Degraded и блокирует волну чарта навсегда.
- Чарт заменяет CMD образа — `args` снова называют `app-config.production.yaml`; порт чарт задаёт переменной
  `APP_CONFIG_backend_listen_port`, поэтому `backend.listen` в конфиге — объект, не строка `':7007'`.
- Профиль `backstage` = minimal + Crossplane и API 25 + портал + `backstage-team`.

## Каталог

| Источник | Что | Как обновляется |
|---|---|---|
| `catalog/` в образе | 5 систем, Component на каждый подпроект и на репо, группа, 3 API (OpenAPI каталога 02, gRPC и AsyncAPI из 14), шаблон | сборкой образа; `catalog-check.sh` сверяет с каталогами репо |
| `catalog-team/` на GitHub (`main`) | Component заказанных приложений | каталог сам перечитывает URL-локацию раз в несколько минут |

TechDocs: исходники корня, 25, 26, 27 раскладывает `build-image.sh` (README → `index.md`, `docs/` без рабочих
бумаг, `mkdocs.yml`) в `catalog/techdocs/` образа; `backstage.io/techdocs-ref: dir:./techdocs/<имя>`.

## Golden path

Шаблон `templates/new-app/template.yaml` (`scaffolder.backstage.io/v1beta3`):

1. Форма: имя `^[a-z][a-z0-9-]{1,30}$`, образ, реплики 1–5, размер базы `small|medium` — проверяется до запуска.
2. Три `fetch:template` в одно дерево: `27-backstage/team/<имя>.yaml` (App из 25), `27-backstage/catalog-team/<имя>.yaml`
   (Component с `backstage.io/kubernetes-label-selector: app.kubernetes.io/name=<имя>`), `impacts/impact_backstage_new-app-<имя>.md`.
3. `publish:github:pull-request` — ветка `backstage/new-app-<имя>`, токен портала (Secret `backstage-github`).
4. После merge: Argo CD `backstage-team` (обычная папка манифестов — шаблон только добавляет файлы) → Crossplane →
   приложение; каталог читает Component с GitHub; плагин Kubernetes находит поды по метке.

## Проверки

- `catalog-check.sh`: каждый подпроект ↔ Component, уникальные имена, TechDocs ровно у `techdocs.list`, определение
  API ссылается на существующий файл репозитория, `providesApis`/`consumesApis` называют объявленные API; фикстуры
  ловят лишний подпроект, определение на несуществующий файл и необъявленный API.
- `e2e.sh` (`e2e.py`): healthcheck; все Component; все API с определениями, `catalog-openapi` — контракт 02; TechDocs 26 собирается (`/api/techdocs/sync/...`) и отдаётся;
  dry-run шаблона (`POST /api/scaffolder/v2/dry-run`) — три файла, App равен фикстуре, имя `Bad_Name` → 400;
  плагин Kubernetes (`POST /api/kubernetes/services/<имя>`) видит поды каталога 02.
- CI `27-backstage.yml`: checks → e2e-kind (тот же `build-image.sh`) → publish на main.
