# 28-bdd-e2e — старт

Нужны JDK 25 (`JAVA_HOME`), Docker; для 19/26 — kind с профилем платформы и `kubectl` в контексте `kind-hephaestus`.

## Самопроверка шагов (без окружения)

```bash
./mvnw -f 28-bdd-e2e/pom.xml verify
```

Шаги против WireMock и mock-сервера Kubernetes, unit-тесты. Пробный прогон сценариев подпроекта (разбор Gherkin и
наличие шагов, ничего не вызывает):

```bash
./mvnw -f 28-bdd-e2e/pom.xml verify -Pbdd -Dsubproject=19-service-mesh -Dcucumber.execution.dry-run=true
```

## Сценарии подпроекта

Окружение поднимают скрипты подпроекта, раннер только проверяет:

```bash
# 06 / 10 — Docker Compose (SKIP_BUILD=true, если образы уже собраны)
06-service-communication/scripts/stack-up.sh
28-bdd-e2e/scripts/run.sh 06-service-communication
docker compose -p hephaestus-06 down -v

# 19 — kind, профиль mesh
platform/bootstrap.sh mesh && 19-service-mesh/scripts/deploy-local.sh
28-bdd-e2e/scripts/run.sh 19-service-mesh -DbaseUrl=http://mesh.localtest.me -Dnamespace=hephaestus-19

# 26 — kind, профиль knative
platform/bootstrap.sh knative && 26-knative/scripts/deploy-local.sh
28-bdd-e2e/scripts/run.sh 26-knative -Dnamespace=hephaestus-26
```

Отчёт: `28-bdd-e2e/target/cucumber/report.html` (в CI — артефакт `bdd-report-NN`).

Параметры (`-D…` или переменные `BDD_…`): `subproject`, `baseUrl` (по умолчанию `http://localhost:8080`),
`composeFile` (по умолчанию `<подпроект>/compose.yaml`), `namespace`, `repoRoot` (по умолчанию `..`; пути Git Bash
вида `/c/Users/…` понимаются).

## Если что-то не так

- **0 сценариев / «No features for subproject»** — опечатка в имени подпроекта или нет `e2e/features`; раннер
  падает намеренно, «зелёный» пустой прогон хуже красного.
- **19: `UnknownHost mesh.localtest.me`** — роутер режет DNS rebinding (FRITZ!Box: исключение для полного имени,
  как в 27).
- **06 `e2e.sh` на Windows молча обрывается** после первого `curl -o /tmp/…` — особенность Git Bash (не BDD); CI
  на Linux её не видит.
