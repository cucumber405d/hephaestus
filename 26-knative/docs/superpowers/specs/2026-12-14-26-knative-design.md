# 26-knative — дизайн

Четвёртый из пяти подпроектов Cloud Native (23 OpenFeature, 24 Chaos Mesh, 25 Crossplane, **26 Knative**, 27 Backstage).
Цель проекта — охват технологий для учебника и собеседований. Вопрос подпроекта: **serverless на Kubernetes** — что
Knative даёт сверх Deployment + HPA/KEDA + Argo Rollouts: масштабирование до нуля по запросам, ревизии с разделением
трафика, события (CloudEvents, Broker/Trigger), которые будят обработчик из нуля, — и сколько стоит холодный старт Java.

## Намерение и почему

В репо уже есть всё, с чем Knative сравнивают: автоскейлинг HPA/KEDA (12), canary через Argo Rollouts (20), события
Kafka (09, 10) и четыре варианта запуска одного каталога с замерами старта (18: под Ready за 8–9 с на JVM, 2–3 с
native). Knative связывает их: при scale-to-zero время старта из 18 становится задержкой первого запроса
пользователя. 26 показывает это числами и даёт учебнику обе половины Knative — Serving (ядро) и Eventing (тонкий срез).

## Цели

- Knative Serving и Eventing на платформе через **Knative Operator** (Helm), ingress — **net-gateway-api на
  существующем Envoy Gateway** (тот же Gateway и host-порт 80, что у всех подпроектов). Профиль платформы `knative`.
- **Serving на опубликованных образах 18** (`fs-catalog-jvm`, `-aot`, `-aot-spring`, `-native`, GHCR) — четыре
  Knative Service, общая база CNPG; без изменения кода и образов 18.
  - scale-to-zero и **холодный старт** первого запроса по каждому варианту (замер, сравнение с «под Ready» из 18);
  - **автоскейлер KPA** по concurrency: всплеск нагрузки → N подов → обратно в ноль;
  - **ревизии и трафик**: две ревизии одного сервиса, раздел 80/20, тег-маршрут к новой ревизии без трафика,
    откат — сравнение с canary Argo Rollouts (20).
- **Eventing, тонкий срез без Kafka:** `PingSource` → `Broker` (MT channel-based, `InMemoryChannel`) → два
  `Trigger` с фильтром по типу события → **своя функция на Java 25** (Knative Service, scale-to-zero), которая
  просыпается от события.
- **Функция `forge-inspector`** (модуль Maven в 26): чистый Java 25 без фреймворка — HTTP-сервер JDK
  (`com.sun.net.httpserver`) и CloudEvents SDK; принимает CloudEvent (binary и structured), различает типы, пишет
  строку лога с id и типом, отвечает 202; неизвестный тип — 400 и лог. Образ Jib, публикация в GHCR. Её холодный
  старт — четвёртая точка сравнения (JVM без фреймворка против Spring из 18).
- Проверки: unit-тесты функции (TDD), e2e на kind, полный замер холодных стартов скриптом на ноутбуке.
- Документы, ADR-0036, сравнение Knative / KEDA / HPA / Argo Rollouts / Kafka-consumer, вопросы учебника «Knative».

## Не цели

- Kafka-источники и KafkaChannel/KafkaBroker (только упоминание в learning-notes).
- Knative Functions (`func` CLI, buildpacks) — упоминание.
- Изменение 18 (код, образы, его Application) и native-сборка функции.
- Kourier как основной путь (только запасной, см. Решения).

## Анти-цели

- Замер, который меряет не то: холодный старт без гарантии, что перед запросом подов действительно ноль, или с
  образом, ещё не скачанным на узел (меряем pull, а не старт).
- Второй ingress-прокси «сбоку» без нужды, путаница «кто здесь ingress».
- Eventing-проверка, которая проходит, даже если функция не просыпалась (например, под уже был жив).
- Платформа, где включённый Knative ломает другие профили (сеть, вебхуки, Gateway).

## Ограничения

- Knative — последняя линия на момент Task 1 (1.24 на 2026-12, требует Kubernetes ≥ 1.35; узлы kind — v1.35).
  Версии Operator, net-gateway-api, Eventing — проверить и записать в `platform/apps/values.yaml` (renovate-комментарии).
- net-gateway-api — бета; Knative тестирует его с Envoy Gateway — **проверить совместимость с нашим Envoy Gateway
  v1.8.3** в Task 1.
- Домен Knative: `knative.localtest.me`, шаблон `{{.Name}}.{{.Domain}}` → `catalog-native.knative.localtest.me`,
  `forge-inspector` — только внутри кластера (`cluster-local`).
- Namespace `hephaestus-26`. Группы/пакеты Java — `de.ibikus.appa.hephaestus...`; Java 25, сборка
  `./mvnw -f 26-knative/pom.xml verify`.
- Ресурсы: четыре сервиса каталога одновременно не держим — по умолчанию все в нуле; ноутбук 2 CPU / ограниченная
  память (как в 18).
- Соглашения репо: impact-файлы, английский в коде/YAML/скриптах, русский в docs, вопросы в `docs/textbook/questions.md`.

## Подходы

- **Что ядро (выбрано C, Dmitry):** A — только Serving; B — только Eventing (с Kafka, тяжёлый профиль);
  C — Serving ядро + тонкий срез Eventing без Kafka.
- **Установка и сеть (выбрано 1, Dmitry):** 1 — Knative Operator + net-gateway-api на Envoy Gateway (один ingress,
  бета); 2 — release-YAML + Kourier (стабильно, но второй прокси); 3 — Operator + Kourier.
- **Обработчик событий (выбрано a, Dmitry):** a — своя функция на чистом Java 25 + CloudEvents SDK; b — готовый
  `event-display` (Go, без кода); c — Spring Cloud Function (холодный старт в секундах, native дорог в CI).

## Решения

- **Платформа:** компонент `knativeOperator` (Helm-чарт оператора, namespace `knative-operator`, волна −2);
  компонент `knative` (волна −1): `KnativeServing` (ingress `gateway-api`, external/local gateways — Gateway
  платформы и свой локальный Gateway Envoy для cluster-local; `config-domain` `knative.localtest.me`;
  `config-autoscaler`: укороченные окна для учебных прогонов — значения строитель подбирает и обосновывает) и
  `KnativeEventing` (MT broker, InMemoryChannel). Профиль `knative` = minimal + оба. Application `knative-apps`
  (путь `26-knative/k8s`, namespace `hephaestus-26`).
- **Serving:** CNPG `Cluster` `kn-db`; четыре `serving.knative.dev/v1 Service` `catalog-{jvm,aot,aot-spring,native}`
  с теми же env/ресурсами/securityContext, что Deployment в 18 (`18-fast-startup/k8s/app/services.yaml`), образы по
  тегам 18; `autoscaling.knative.dev/min-scale: "0"`, target concurrency задаётся явно. Пробы — как в 18 (Knative
  требует одну readiness на порт контейнера — учесть).
- **Ревизии:** сервис `catalog-native` с двумя именованными ревизиями (вторая отличается env, например версией
  в ответе/заголовке — строитель выбирает наблюдаемый признак), `traffic` 80/20 и тег `candidate` без трафика;
  e2e проверяет долю и тег-маршрут.
- **Eventing:** `Broker` `default` в `hephaestus-26`; `PingSource` раз в 10 минут (чаще — функция никогда не успеет уснуть, и e2e не увидит пробуждения из нуля) с типом
  `de.ibikus.hephaestus.forge.inspection` (и данными — какой горн); `Trigger` `inspection` и `Trigger`
  `maintenance` (тип `...forge.maintenance`, его событие шлёт e2e в broker ingress) → `forge-inspector`.
- **Функция:** модуль `26-knative/forge-inspector`, класс-обработчик без HTTP отдельно от сервера (тестируется без
  сети), Jib-образ `hephaestus/knative-forge-inspector`; `PORT` из env (Knative задаёт 8080).
- **Проверки:**
  - unit (JUnit): разбор binary и structured CloudEvent, известные типы → 202, неизвестный → 400, без обязательных
    атрибутов → 400; HTTP-тест сервера на случайном порту;
  - `scripts/e2e.sh` на kind: все ksvc Ready; сервис в нуле (0 подов) → первый запрос 200 и время холодного старта
    напечатано (CI: `jvm` и `native`), повтор — тёплый; всплеск конкурентных запросов → >1 пода → обратно 0;
    раздел трафика 80/20 в пределах допуска на N запросов и тег `candidate` отвечает новой ревизией;
    событие `maintenance` в broker → `forge-inspector` поднялся из нуля (0 подов перед отправкой, под создан после
    неё), строка лога с id события;
  - `scripts/cold-start.sh` (ноутбук): все четыре варианта + функция, n=5, медиана; образы заранее на узлах;
    перед каждым замером ожидание 0 подов → таблица в learning-notes.
- **CI** `26-knative.yml`: verify (функция), checks (биты, kustomize, рендер платформы профилей `knative`/`full`/
  default), e2e-kind (bootstrap `knative`, `e2e.sh`), publish на main (образ функции).
- **Запасной путь:** если net-gateway-api не работает с нашим Envoy Gateway — Kourier за HTTPRoute платформы;
  решение и причина — в ledger и ADR-0036.

## Что остаётся строителю

Точные версии и совместимость, значения окон автоскейлера, раскладка ресурсов KnativeServing/Eventing, способ
замера холодного старта (curl `time_total` от запроса до ответа), допуск для доли трафика, наблюдаемый признак
ревизии, детали CloudEvents SDK (модули, JSON-формат).

## Открытые риски

- net-gateway-api (бета) против Envoy Gateway v1.8.3; cluster-local Gateway.
- Каталог 18 при старте ходит в базу и (Flyway) мигрирует: холодный старт включает подключение к Postgres —
  так и записать, это честная часть цены.
- Память kind: Knative (activator, autoscaler, controller, webhook, eventing) + платформа minimal.
- Вебхуки Knative и гонки установки (см. находку 20 с вебхуком CNPG): ждать готовности вебхуков перед apply.
