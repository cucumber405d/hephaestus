# 25-crossplane — дизайн

Третий из пяти подпроектов Cloud Native (23 OpenFeature, 24 Chaos Mesh, **25 Crossplane**, 26 Knative, 27 Backstage).
Цель проекта — охват технологий для учебника и собеседований. Вопрос подпроекта: **платформа как API** — как
платформенная команда даёт продуктовым командам свои ресурсы Kubernetes (`Database`, `App`), за которыми стоит
сборка из многих объектов, и как Crossplane держит их в заявленном состоянии.

## Намерение и почему

До сих пор каждый подпроект приносил свои манифесты: кластер CNPG, Job миграций, Deployment, Service, HTTPRoute —
десятки строк, повторяющихся от подпроекта к подпроекту (каталог 02 на платформе — `platform/components/catalog`,
~200 строк). 25 прячет это за API платформы: команда пишет `App` на ~15 строк, Crossplane собирает остальное и
исправляет дрейф. Облака нет (без аккаунтов и SaaS — правило проекта): Crossplane v2 собирает любые ресурсы
Kubernetes, поэтому «инфраструктура» здесь — CNPG, а не RDS.

## Цели

- Crossplane v2 (namespaced XR, без claims) — компонент платформы, профиль `crossplane`.
- Два API платформы:
  - `Database` (namespaced XR): размер `small|medium`, версия Postgres → кластер CNPG и секрет подключения с
    предсказуемым именем;
  - `App` (namespaced XR): образ, реплики, хост, `database: {size}` → вложенная `Database`, Job миграции,
    Deployment, Service, HTTPRoute.
- Композиции на `function-go-templating` + `function-auto-ready`.
- Приложение — **каталог 02, уже опубликованный образ** (`containers-ci-catalog` из 03): в 25 нет Java-кода, только
  API платформы и заказ команды.
- Разделение ролей в GitOps: Application «API платформы» (XRD, Composition) и Application «команда» (XR `App` в
  namespace команды).
- Проверки: `crossplane render` с фикстурами (без кластера, TDD), e2e на kind — создание, обновление, дрейф,
  валидация, удаление.
- Документы, ADR-0035, сравнение Crossplane / Helm / Kustomize / оператор, вопросы учебника.

## Не цели

- Облачные провайдеры и managed resources (AWS/Azure/GCP); provider-sql.
- Свой код функций (KCL, Python, Go-SDK) — только упоминание в learning-notes.
- Crossplane Operations (v2) — раздел в learning-notes.
- Замена существующего компонента каталога платформы.

## Анти-цели

- API, который протекает: команда не должна указывать имена секретов, классы хранилища, параметры CNPG.
- Композиция, которую можно проверить только на кластере.
- Удаление `App`, оставляющее базу или поды.

## Ограничения

- Crossplane — последняя v2 на момент Task 1 (линия 2.4/2.5, проверить), Helm-чарт `crossplane-stable/crossplane`,
  namespace `crossplane-system`; функции — пакеты `function-go-templating`, `function-auto-ready` (версии проверить).
- Crossplane должен иметь права на CNPG `Cluster`, `Deployment`, `Job`, `Service`, `HTTPRoute`: ClusterRole с меткой
  `rbac.crossplane.io/aggregate-to-crossplane: "true"`.
- Namespace команды `hephaestus-25`, хост `crossplane.localtest.me`, группа API `platform.hephaestus.ibikus.de`.
- `crossplane render` запускает функции в Docker — на ноутбуке и в CI есть.
- Существующие соглашения: impact-файлы, английский в YAML и скриптах, русский в docs.

## Подходы

- **Что создаёт Crossplane (выбрано A, Dmitry):** A — API платформы над ресурсами в кластере (CNPG);
  B — базы и роли внутри существующего Postgres (provider-sql) — «Terraform для БД», о платформе почти ничего;
  C — облако — аккаунт, ключи, счёт.
- **Высота абстракции (выбрано 2, Dmitry):** 1 — только `Database`; 2 — `Database` и `App` над ней (композиция
  композиций, полная абстракция v2).
- **Язык композиций (выбрано b, Dmitry):** a — patch-and-transform (многословно; покажем `Database` и на нём для
  сравнения в learning-notes), b — go-templating (читается как манифест, `crossplane render` в CI), c — KCL/Python
  (ещё язык и образ).

## Решения

- **API `Database`** (`platform.hephaestus.ibikus.de/v1alpha1`, `XRD` v2, `scope: Namespaced`): `spec.size`
  (`small` = 1 инстанс 1 Gi, `medium` = 2 инстанса 2 Gi; enum), `spec.postgresVersion` (`16|17`, по умолчанию 17).
  Состав: CNPG `Cluster` `<имя>-db` с `bootstrap.initdb` (база и владелец — имя XR). Статус: `status.secretName`
  (`<имя>-db-app` — секрет, который создаёт CNPG), `status.host` (`<имя>-db-rw`). CEL-правило: `medium` только с
  `postgresVersion: 17` — пример валидации на уровне API.
- **API `App`**: `spec.image`, `spec.replicas` (1–5), `spec.host`, `spec.database.size`; опционально `spec.port`
  (по умолчанию 8080). Состав: вложенная `Database` `<имя>`, Job миграции (тот же образ, Flyway, как в платформенном
  каталоге), Deployment (env из `status` вложенной `Database`, пробы, securityContext как в репо), Service, HTTPRoute к
  платформенному Gateway. `function-auto-ready` — `App` Ready, когда готовы части.
- **Доставка:** компонент `crossplane` (Helm + `Function`-пакеты + aggregate ClusterRole, волна −2/−1), Application
  `platform-apis` (путь `25-crossplane/apis`: XRD + Composition), Application `crossplane-team` (путь
  `25-crossplane/team`: namespace команды + XR `App` каталога). Профиль `crossplane` = minimal + три.
- **Проверки:**
  - `scripts/test/render-check.sh`: `crossplane render` для каждой фикстуры `test/render/<случай>/{xr,expected}.yaml`
    (Database small/medium, App), сравнение с нормализованным выводом;
  - `scripts/e2e.sh` на kind: `App` Ready → каталог отвечает через ingress; `replicas: 2` → Deployment
    масштабирован; удалённый вручную Deployment возвращён Crossplane (дрейф); `Database` с `size: huge` и `medium`+16
    отвергнуты API (OpenAPI enum и CEL); удаление `App` → исчезают поды и кластер CNPG.

## Что остаётся строителю

Точные версии Crossplane и функций, формат нормализации вывода `render`, раскладка ресурсов в шаблонах, тайминги
ожиданий e2e, версия образа каталога (последний опубликованный тег из `platform/components/catalog`).

## Открытые риски

- Права Crossplane на чужие CRD (CNPG, Gateway API): без aggregate ClusterRole композиция молча не создаст ресурс.
- Порядок: вложенная `Database` должна быть Ready до Job миграции — шаблон создаёт Job только когда `status` базы
  заполнен (observed state в функции).
