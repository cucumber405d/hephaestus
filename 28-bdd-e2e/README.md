# 28-bdd-e2e — e2e на Gherkin (Cucumber-JVM)

Те же e2e-проверки подпроектов, что в их `scripts/e2e.sh`, — но как сценарии на **Gherkin**, читаемые без знания
bash и `curl`. Шаги — общий модуль на Java: HTTP (REST Assured), ожидания (Awaitility), Docker Compose, Kubernetes
(fabric8), предметная область «Мастерской» (заказ, остаток, сага) и платформа (mesh, Knative).

```
<NN>/e2e/features/*.feature        ← сценарии лежат рядом с подпроектом (docs as code)
          │
28-bdd-e2e  BddRunner (JUnit Platform Suite + Cucumber)
          │   steps/http · wait · compose · kube        техника
          │   steps/domain   OrderSteps, SagaSteps        «Мастерская»
          │   steps/platform MeshSteps, KnativeSteps      платформа
          ▼
окружение подпроекта — поднимают его скрипты: stack-up.sh (Compose) / deploy-local.sh (kind)
```

Переведены: **06** (REST через gateway), **10** (сага, outbox), **19** (Istio ambient), **26** (Knative). Bash-путь
остаётся; в CI оба пути идут один за другим на одном окружении и оба должны быть зелёными.

- Запуск: [docs/start.md](docs/start.md)
- Устройство: [docs/architecture.md](docs/architecture.md)
- bash против BDD, таблицы соответствия: [docs/learning-notes.md](docs/learning-notes.md)
- Решение: [ADR-0038](../docs/adr/0038-bdd-e2e-cucumber.md)
