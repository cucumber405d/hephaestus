# 25 — Crossplane: заметки, сравнения, уроки

Цифры — прогон `e2e.sh` 2026-12-14, ноутбук Dmitry (Windows, Docker Desktop, kind из 3 узлов), прогретый кластер
(образ каталога и Postgres уже на узлах), n=1.

## Цифры

| Шаг | Время |
|---|---|
| Второе App с нуля до Ready (база small → миграция → Deployment) | 39 с |
| Удалённый Deployment вернулся | 10 с |
| Удаление App: нет ни Cluster, ни Deployment, ни подов | 6 с |
| `render-check`, 6 случаев, функции в Docker | ~1 мин (первый раз дольше: образы функций) |

## Сколько строк и у кого

| | Строк |
|---|---|
| Каталог на платформе руками (`platform/components/catalog/catalog.yaml`) | 215 |
| Тот же каталог заказом команды (`team/catalog-app.yaml`) | 12 |
| API платформы: XRD и композиции `Database` и `App` | ~390 |

Строки не исчезли — они переехали к платформенной команде и написаны один раз. Выигрыш — с каждой следующей командой
и с тем, что команда больше не знает про CNPG, секреты и порядок миграций.

## go-templating против patch-and-transform

Та же `Database` написана дважды: [apis/database/composition.yaml](../apis/database/composition.yaml)
(go-templating, 57 строк) и [test/render/database-pt/composition.yaml](../test/render/database-pt/composition.yaml)
(patch-and-transform, 91 строка); у обоих случаев `render-check` один и тот же `expected.yaml`.

- P&T декларативен: базовый ресурс + патчи `FromCompositeFieldPath` с трансформациями (`map` small→1, `convert` в
  int64, `string Format`). Нет циклов и условий «создать ресурс, только если» — `App` с его стадиями (Job после базы,
  Deployment после Job) на P&T не пишется.
- P&T берёт статус из **наблюдаемого** ресурса (`ToCompositeFieldPath`): на первом цикле статуса нет; фикстуре нужен
  `observed.yaml`. go-templating пишет статус из того, что знает сразу.
- go-templating читается как манифест, но это текстовый шаблон: ошибка отступа ломает YAML на рендере. Поэтому
  `crossplane composition render` в CI обязателен.
- Дальше: функции на KCL, Python или Go SDK — свой язык и тесты; и смешанные конвейеры (P&T, затем go-templating).

## Crossplane, Helm, Kustomize, оператор

| | Helm / Kustomize | Оператор (CNPG, Strimzi) | Crossplane |
|---|---|---|---|
| Что это | генерация манифестов до применения | контроллер на Go для одного вида ресурсов | контроллер общего назначения; API и логика — данные (XRD + Composition) |
| Когда работает | один раз при `helm install` / sync Argo CD | постоянно | постоянно: исправляет дрейф, ждёт наблюдаемое состояние |
| Порядок «Job после базы» | хуки, волны Argo CD | в коде | условие в композиции по наблюдаемому статусу |
| API для команды | values-файл, у каждого чарта свой | CRD оператора, но его поля — внутренняя кухня | своя CRD платформы с валидацией (OpenAPI, CEL) |
| Цена | — | писать и сопровождать контроллер | ещё один контрольный план, функции, права на чужие CRD |

Они не взаимоисключающие: здесь Argo CD доставляет XRD и заказ, Crossplane собирает, а CNPG управляет Postgres.

## Crossplane v2: что изменилось

- **Namespaced XR, без claims.** В v1 команда создавала claim в своём namespace, а XR был cluster-scoped. В v2 XR
  сам живёт в namespace (`scope: Namespaced`) и собирает ресурсы там же; claims остались только для legacy XR.
- **Любые ресурсы Kubernetes,** не только managed resources провайдеров: Deployment, Job, CNPG Cluster.
- **CLI — отдельный проект** с v2.3: `crossplane composition render`, `crossplane resource trace`, скачивание с
  `cli.crossplane.io` (раньше `crossplane render`, `crossplane beta trace`).
- **Operations** (`Operation`, `CronOperation`, `WatchOperation`): функции, запускаемые не для композиции, а для
  задач эксплуатации (проверка сертификатов, плановые действия). В 25 не использованы.

## Уроки

- **Без прав композиция молчит.** Crossplane создаёт только то, на что у его сервисного аккаунта есть права;
  aggregate ClusterRole с меткой `rbac.crossplane.io/aggregate-to-crossplane` — часть API платформы.
- **Порядок — через наблюдаемое состояние.** Функция видит, что уже есть в кластере; «создать Job, когда база
  Ready» — это `if` по наблюдаемому статусу. Отсюда три стадии фикстур App.
- **Job нельзя изменить — меняй имя.** Хэш образа в имени Job: обновление образа = новая миграция, Deployment ждёт её.
- **Короткие имена ресурсов конфликтуют.** `kubectl get app` — это и наш `App`, и Argo CD `Application` (short name
  `app`). Сразу после установки XRD кэш discovery kubectl ещё не знает новый CRD, и `app` уходит к Argo CD: первый
  прогон e2e 10 минут не видел готовый `App catalog`. В скриптах — только полные имена
  (`apps.platform.hephaestus.ibikus.de`).
- **API отклоняет до композиции.** enum и CEL-правило проверяет API-сервер: невалидная `Database` не создаётся
  вовсе, `kubectl apply --dry-run=server` это показывает.
