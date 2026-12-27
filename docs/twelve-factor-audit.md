# Аудит Twelve-Factor и «15 factors» — Hephaestus

Живой документ: состояние всего репозитория, а не одного подпроекта. Первый аудит сделан после 12
([ADR-0007](adr/0007-twelve-factor-audit.md)); с [ADR-0039](adr/0039-twelve-factor-living-audit.md) механические
правила проверяет CI, а таблица обновляется вместе с изменением, которое её касается.

Статус: ✔ выполнено, ◐ выполнено с осознанным упрощением (в ADR-0039), ✘ нарушено.
**Машина** — правило проверяет `22-quality-gates/scripts/test/twelve-factor-check.sh` (джоб `ci-guard`) по всем
сервисам (`src/main/resources/application.yaml`) и манифестам.

| Фактор | Статус | Доказательство | Где | Машина |
|---|---|---|---|---|
| I Codebase | ✔ | монорепозиторий, один сервис = один образ `ghcr.io/…/<подпроект>-<сервис>` (`publish-image.yml`) | все | — |
| II Dependencies | ✔ | Maven Wrapper, родительский POM с BOM (Spring Boot, Spring Cloud, Modulith), Jib без Dockerfile, Renovate | корень, 02, 03, 22 | — |
| III Config | ◐ | только переменные окружения: `${ENV:default}` в каждом `application.yaml`, ConfigMap и Secret в Kubernetes (04), OpenBao и External Secrets (21) | все | нет захардкоженных `localhost`; Secret с литералами — только из списка исключений |
| IV Backing services | ✔ | PostgreSQL, Kafka, Redis, в 30 ещё MongoDB, Valkey и OpenSearch, в 31 языковая модель (Ollama) — по адресу из окружения; CloudNativePG, Strimzi (05); Testcontainers и Compose; база по заявке Crossplane (`Database`, 25) | 02+, 05, 25, 30, 31 | — |
| V Build, release, run | ✔ | CI → образ `sha-<7>` в GHCR → тег в `kustomization.yaml` → Argo CD (05); выкатка и откат — Argo Rollouts с анализом (20); подпись образов и допуск в кластер (21) | 03, 05, 20, 21 | — |
| VI Processes | ✔ | состояние только в подключаемых хранилищах (PostgreSQL, Kafka, Redis; в 30 — MongoDB, Valkey, OpenSearch); сессия шлюза-BFF — в Redis (Spring Session), два экземпляра шлюза делят её: `SharedSessionIT`, второй шлюз в `07/scripts/e2e.sh` | все, 07, 12 | — |
| VII Port binding | ✔ | встроенный сервер на `${PORT}`; Service, HTTPRoute | все | `server.port: ${PORT…}` |
| VIII Concurrency | ✔ | масштаб процессами: KEDA по лагу Kafka (12), до нуля в Knative (26); типы процессов — веб, потребители, воркеры Temporal (17), Kafka Connect (15); виртуальные потоки внутри (01) | 01, 12, 15, 17, 26 | — |
| IX Disposability | ✔ | мягкая остановка, фаза остановки 20 с — меньше `terminationGracePeriodSeconds`; пробы; `preStop`, PodDisruptionBudget, `peak.sh rollout` (12); быстрый старт — AOT, CDS, native (18) | все, 12, 18 | `shutdown: graceful`, `timeout-per-shutdown-phase`, пробы |
| X Dev/prod parity | ◐ | те же образы и манифесты в kind; Testcontainers и Compose с теми же версиями PostgreSQL и Kafka | 04, 05 | — |
| XI Logs | ✔ | JSON в stdout (Elastic Common Schema) у всех сервисов; OpenTelemetry → Loki (11) | все, 11 | `logging.structured.format.console: ecs` |
| XII Admin processes | ✔ | Flyway при старте и Job `*-migrate` (04, 07); Job `stock-refill`, CronJob очистки outbox (12); переотправка DLT (09) | 04, 07, 09, 12 | схему меняет только Flyway (`ddl-auto` не `update`/`create`) |
| API first | ✔ | OpenAPI и Swagger UI (02), gRPC, AsyncAPI, Avro в Apicurio, контрактные тесты (14), API в портале (27) | 02, 14, 27 | — |
| Telemetry | ✔ | трейсы, метрики, логи — OpenTelemetry → Grafana-стек (11) | 11 | — |
| AuthN/AuthZ | ◐ | Keycloak, OAuth2, BFF и resource server (07); секреты Keycloak из OpenBao (21); mTLS и AuthorizationPolicy в mesh (19) | 07, 19, 21 | — |

## Осознанные упрощения (ADR-0039)

| Фактор | Упрощение | Почему так | Как без него |
|---|---|---|---|
| III | пароли для разработки в Git: `07-security/k8s/oauth2-secrets.yaml`, `07-security/k8s/redis.yaml`, `15-cdc-debezium/k8s/app/secrets.yaml` (помечены local-only) | учебный кластер на ноутбуке; подпроект показывает свою тему, а не управление секретами | OpenBao и External Secrets — 21 |
| X | один брокер Kafka (`min.insync.replicas: 1`), один экземпляр PostgreSQL на сервис | kind на ноутбуке; три брокера и реплики баз съели бы память | `replicas` у KafkaNodePool и `instances` у CNPG Cluster — те же манифесты |
| AuthN/AuthZ | сервисы вне 07, 19, 21 без аутентификации | в каждом подпроекте своя тема; безопасность разобрана отдельно | 07: resource server и токены сервисов |

## Проверка

```bash
22-quality-gates/scripts/test/twelve-factor-check.sh    # механические правила + фикстуры
07-security/scripts/e2e.sh                               # VI: второй шлюз знает сессию первого
12-scaling-operations/scripts/peak.sh rollout            # IX: выкатка под нагрузкой без потерь
```

Учебник: глава 2.9 «Cloud Native и двенадцать факторов» (`docs/textbook`).
