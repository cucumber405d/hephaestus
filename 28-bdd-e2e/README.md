# 28-bdd-e2e — e2e на Gherkin (Cucumber-JVM)

Те же e2e-проверки подпроектов, что в их `scripts/e2e.sh`, — но как сценарии на **Gherkin**, читаемые без знания
bash и `curl`. Шаги — общий модуль на Java: HTTP (REST Assured), ожидания (Awaitility), Docker Compose, Kubernetes
(fabric8), предметная область «Мастерской» (заказ, остаток, сага) и платформа (mesh, Knative).

```
<NN>/e2e/features/*.feature        ← сценарии лежат рядом с подпроектом (docs as code)
          │
28-bdd-e2e  BddRunner (JUnit Platform Suite + Cucumber)
          │   steps/http · wait · compose · kube        техника
          │   steps/domain   Order-, Saga-, Supply-,       «Мастерская»
          │                  Notification-, Security-, ShopSteps …
          │   steps/platform Mesh-, Knative-, TelemetrySteps платформа
          ▼
окружение подпроекта — поднимают его скрипты: stack-up.sh (Compose) / deploy-local.sh (kind)
```

Переведены: **06** (REST через gateway), **07** (Keycloak, PKCE, роли), **08** (resilience, Toxiproxy), **09** (Kafka:
ретраи, DLT, consumer и share group), **10** (сага, outbox), **11** (трассы, метрики, логи), **13** (Strangler Fig), **14** (gRPC, Avro), **15**
(Debezium), **16** (журнал событий), **17** (оркестрация workflow), **18** (каталог в четырёх вариантах запуска),
**19** (Istio ambient), **20** (canary, blue-green, burn-rate alert — частично), **21** (секреты из OpenBao, TLS,
допуск образов — частично), **25** (Crossplane), **26** (Knative), **27** (Backstage), **30** (карточки, корзина,
поиск). Bash-путь остаётся; в CI оба пути идут один за другим на одном окружении и оба должны быть зелёными.

- Запуск: [docs/start.md](docs/start.md)
- Устройство: [docs/architecture.md](docs/architecture.md)
- bash против BDD, таблицы соответствия: [docs/learning-notes.md](docs/learning-notes.md)
- Решение: [ADR-0038](../docs/adr/0038-bdd-e2e-cucumber.md)
