# 17 — запуск

## Что нужно

JDK 25, Docker, curl, python3; для платформы — kind, kubectl, helm. Temporal CLI не нужен: dev server идёт
образом `temporalio/temporal:1.10.1`.

## Сборка и тесты

```bash
./mvnw -f 17-workflow-orchestration/pom.xml clean spotless:apply verify
```

Ключевые тесты Ordering: `OrderWorkflowTest` (сага и шаг получения на `TestWorkflowEnvironment` со скачками
времени: 14 дней за миллисекунды), `ReplayTest` (истории v1 против текущего кода; вариант без `getVersion` падает),
`RealServerIT` (настоящий Temporal в Testcontainers, участники-заглушки: имена activity и сигналы),
`StartRobustnessIT`, `OrdersControllerIT`, ArchUnit (`workflow` без Spring, JDBC, часов, `Random`, `Thread`).
Участники: `*ActivitiesIT` на `TestActivityEnvironment` (идемпотентность, компенсация раньше действия).

Фикстуры replay записываются один раз и коммитятся (рекордер всегда пишет v1):

```bash
./mvnw -f 17-workflow-orchestration/pom.xml -pl ordering test -Dtest=HistoryRecorder -Dhistories.record=true
```

## End to end в Docker Compose (то же, что CI)

```bash
17-workflow-orchestration/scripts/e2e.sh              # SKIP_BUILD=true, KEEP_STACK=true
```

Порты при `KEEP_STACK=true`: ordering 18080, payment 18081, inventory 18082, delivery 18083, Temporal 17233,
UI http://localhost:18233. Рычаги участников: `PUT /admin/faults`
`{"failCustomers":[…],"transientFailures":N,"delayMs":N}` — все три поля (Jackson 3 не принимает пропущенный
примитив).

```bash
curl -s -XPOST localhost:18080/api/orders -H 'Content-Type: application/json' -H 'Idempotency-Key: k1' \
  -d '{"customerId":"alice","lines":[{"sku":"ANVIL-01","quantity":1}]}'
curl -s localhost:18080/api/orders/<id>            # статус и история
curl -s localhost:18080/api/orders/<id>/live       # query самого workflow: шаг, ждёт до, напоминания
curl -s -XPOST localhost:18080/api/orders/<id>/receipt
curl -s -XPOST localhost:18080/api/orders/<id>/cancel -H 'Content-Type: application/json' -d '{"reason":"…"}'
```

## Учения и сверка

```bash
17-workflow-orchestration/scripts/drills.sh all       # или номер 1..6; BUILD=true пересобирает образы
17-workflow-orchestration/scripts/test/reconcile-fixture.sh
```

Результаты — `target/drills/results.md`, улики упавшего учения — в его каталоге `target/drills/<время>-<n>/`.
Учение 6 само собирает образы `hephaestus/wf-ordering:jib-v1` и `:jib-unsafe` (`-Dwf.variant=v1|unsafe`).

## На платформе (kind)

```bash
platform/bootstrap.sh minimal                         # если кластера нет: Gateway, CNPG
17-workflow-orchestration/scripts/deploy-local.sh     # образы в kind, CNPG, чарт Temporal 1.8.0, сервисы
17-workflow-orchestration/scripts/live.sh             # заказ → CONFIRMED → query → signal → RECEIVED; UI
```

http://wf.localtest.me — API заказов, http://temporal.localtest.me — UI Temporal. Через Argo CD — флаг
`workflowOrchestration` в `platform/apps/values*.yaml` (Applications `temporal-17` и `workflow-orchestration`).
