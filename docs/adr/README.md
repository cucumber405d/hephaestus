# Architecture Decision Records

Решения проекта Hephaestus в формате MADR 4.0 — как и почему см. [ADR-0000](0000-use-madr.md).
Новый ADR: скопировать [`template.md`](template.md) в `NNNN-kebab-title.md` (следующий номер), заполнить,
добавить строку в таблицу ниже в том же коммите.

| № | Решение | Статус | Область |
|---|---|---|---|
| [0000](0000-use-madr.md) | Решения записываем как ADR в формате MADR, в Markdown | accepted | весь репозиторий |
| [0001](0001-peak-sale-success-criteria.md) | Критерий успеха «пиковой распродажи» — ни один принятый заказ не потерян | accepted | 12 |
| [0002](0002-autoscaling-keda-kafka-lag.md) | Автомасштабирование — KEDA, консьюмеры по лагу Kafka, вход по CPU | accepted | 12, platform |
| [0003](0003-no-loss-on-scaling-and-rollouts.md) | Ничего не теряем при масштабировании и обновлении | accepted | 12 |
| [0004](0004-load-generation-gatling.md) | Нагрузка — Gatling (Java SDK), открытая модель | accepted | 12 |
| [0005](0005-disruptions-during-peak.md) | Помехи во время пика — обновление, удаление подов, drain узла | accepted | 12 |
| [0006](0006-deployment-on-platform.md) | Сага из 11 на общей платформе, без нового Java-кода | accepted | 12, platform |
| [0007](0007-twelve-factor-audit.md) | Аудит 12 факторов — таблица и CronJob | superseded by [0039](0039-twelve-factor-living-audit.md) | весь репозиторий |
| [0008](0008-connection-budget.md) | Бюджет соединений: реплики × пул ≤ того, что выдержит база | accepted | 12 |
| [0009](0009-strangler-fig-new-to-new.md) | Strangler Fig для Forge: новые в новый, старые доживают в старом | accepted | 13 |
| [0010](0010-module-boundaries-and-events.md) | Границы модулей — Spring Modulith; события; модуль владеет своими таблицами | accepted | 13 |
| [0011](0011-anti-corruption-layers.md) | Anti-Corruption Layer к поставщику и к монолиту | accepted | 13 |
| [0012](0012-contracts-module.md) | Контракты — свой модуль со своей версией, сервисы её фиксируют | accepted | 14 |
| [0013](0013-avro-apicurio-backward.md) | События — Avro в Apicurio, BACKWARD, схемы регистрирует пайплайн | accepted | 14 |
| [0014](0014-pact-consumer-driven.md) | Синхронный контракт — Pact (consumer-driven), без брокера на старте | accepted | 14 |
| [0015](0015-outbox-delivery-by-cdc.md) | Доставка outbox через CDC (Debezium), relay — для сравнения | accepted | 15 |
| [0016](0016-outbox-carries-avro-bytes.md) | В outbox готовые байты Avro, Connect их не конвертирует | accepted | 15 |
| [0017](0017-own-event-store-on-postgresql.md) | Свой event store на PostgreSQL, без EventStoreDB/Axon | accepted | 16 |
| [0018](0018-global-order-by-transaction-id.md) | Глобальный порядок чтения журнала — (tx_id, position) ниже xmin | accepted | 16 |
| [0019](0019-journal-as-outbox.md) | Журнал событий как outbox — publisher со своим checkpoint | accepted | 16 |
| [0020](0020-orchestration-engine-temporal.md) | Оркестрация саги — Temporal (код), не Camunda 8 и не своя таблица | accepted | 17 |
| [0021](0021-activities-in-participant-workers.md) | Шаги саги — activity в воркерах участников, очередь у каждого | accepted | 17 |
| [0022](0022-workflow-versioning-getversion-replay.md) | Изменение workflow — `getVersion` и replay-тесты в каждой сборке | accepted | 17 |
| [0023](0023-images-by-dockerfile-with-training.md) | Образы 18 — Dockerfile с тренировочным прогоном AOT cache, а не Jib/Buildpacks | accepted | 18 |
| [0024](0024-default-startup-path.md) | Быстрый старт по умолчанию — JVM + AOT cache; native — по показаниям | accepted | 18, весь репозиторий |
| [0025](0025-service-mesh-istio-ambient.md) | Service mesh платформы — Istio Ambient по namespace; Gateway API, API Istio — где стандарта нет | accepted | платформа, 19 |
| [0026](0026-resilience-mesh-or-code.md) | Устойчивость вызовов — что в mesh (outlier, ретраи 503), что в коде (circuit breaker, таймауты) | accepted | весь репозиторий |
| [0027](0027-progressive-delivery-argo-rollouts.md) | Прогрессивная доставка — Argo Rollouts, canary на весах Gateway API с анализом метрик waypoint | accepted | платформа, 20 |
| [0028](0028-slo-as-code-burn-rate.md) | SLO как код — Sloth, multi-window multi-burn-rate алерты, Alertmanager | accepted | платформа, 20 |
| [0029](0029-signed-images-admission.md) | Подпись и допуск образов — cosign с ключом в OpenBao Transit и keyless, аттестации SBOM и Trivy, Kyverno | accepted | платформа, 21 |
| [0030](0030-secrets-openbao-external-secrets.md) | Секреты — OpenBao как хранилище, External Secrets как доставка, ни одного секрета в Git | accepted | платформа, 21 |
| [0031](0031-quality-gates.md) | Quality gates — профиль `quality` (Error Prone, NullAway, PIT), строгий на 02, свой SonarQube Community | accepted | весь репозиторий, 02, 22 |
| [0032](0032-renovate.md) | Обновление зависимостей — Renovate как GitHub App, без автомержа | accepted | весь репозиторий |
| [0033](0033-feature-flags-openfeature-flagd.md) | Флаги — OpenFeature, flagd in-process, флаги из git с переключением в кластере | accepted | 23, платформа |
| [0034](0034-chaos-mesh.md) | Хаос-эксперименты — Chaos Mesh, эксперименты в git под управлением скриптов, сервисы 08 как объект | accepted | 24, платформа |
| [0035](0035-crossplane-platform-apis.md) | Платформа как API — Crossplane v2, namespaced `Database` и `App` над ресурсами кластера, композиции на go-templating | accepted | 25, платформа |
| [0036](0036-knative-serverless.md) | Serverless — Knative через Operator, net-gateway-api на Envoy Gateway, каталоги 18 и функция на чистом Java | accepted | 26, платформа |
| [0037](0037-backstage-portal.md) | Портал разработчика — своё приложение Backstage, каталог Hephaestus, golden path через pull request | accepted | 27, платформа |
| [0038](0038-bdd-e2e-cucumber.md) | e2e на Gherkin — Cucumber-JVM, общий модуль шагов в 28, сценарии в подпроектах, bash-путь остаётся | accepted | 28; 06, 10, 19, 26 |
| [0039](0039-twelve-factor-living-audit.md) | Twelve-Factor — живой аудит в корне, механические правила в CI, осознанные упрощения | accepted | весь репозиторий |
| [0040](0040-openapi-breaking-check.md) | Ломающие изменения REST-контракта — oasdiff в CI против предыдущей версии контракта | accepted | 02 |
| [0041](0041-backup-seaweedfs-barman-plugin.md) | Бэкап PostgreSQL — Barman Cloud Plugin, S3-хранилище SeaweedFS вне кластера, восстановление в новую базу | accepted | 29, платформа |
| [0042](0042-storage-per-task.md) | Хранилище под задачу — PostgreSQL с JSONB по умолчанию, Valkey для корзины, OpenSearch для поиска, по замерам | accepted | 30 |
| [0043](0043-search-as-cdc-projection.md) | Поисковый индекс — проекция таблицы каталога через Debezium и compacted topic, перестроение с псевдонимом | accepted | 30 |
| [0044](0044-classic-patterns-in-01.md) | Паттерны (GoF, интеграция сообщений, конкурентность, представление) — отдельным модулем `patterns` в 01 без фреймворка, а не внутри сервисов | accepted | 01, учебник |
| [0045](0045-architecture-model-and-arc42.md) | Архитектура — одна модель Structurizr, документ arc42 из ссылок, реестр ADR на GitHub с проверкой | accepted | весь репозиторий |
| [0046](0046-model-proposes-human-confirms.md) | Модель предлагает, человек подтверждает — инструменты MCP только читают, корзину меняет REST | accepted | 31 |
| [0047](0047-judge-the-model-by-code.md) | Качество модели измеряет код на размеченных вопросах, а CI проверяет наш код на заглушке | accepted | 31 |
| [0048](0048-licence-allow-list.md) | Лицензии зависимостей — список разрешённых и проверка SBOM от плагина CycloneDX | proposed | весь репозиторий |
| [0049](0049-dora-from-git-and-api.md) | Метрики DORA — скрипт поверх истории Git и API GitHub, а не готовый продукт | proposed | весь репозиторий |
| [0050](0050-audit-trail-in-the-order-transaction.md) | Журнал аудита — таблица в базе Ordering, запись в транзакции заказа, изменить её не даёт триггер | proposed | 07 |
| [0051](0051-rate-limit-in-the-gateway.md) | Ограничение частоты запросов — фильтр шлюза со счётчиком в Redis | proposed | 07 |
