# 28-bdd-e2e — заметки

## bash против BDD — на одних и тех же проверках

| | 06 | 10 | 19 | 26 |
|---|---|---|---|---|
| Строк bash (`e2e.sh` + `lib.sh`) | 76 | 151 | 215 | 116 |
| Строк Gherkin (`e2e/features`) | 54 | 87 | 92 | 35 |
| Проверок (`ok` в bash) | 10 | 14 | 14 | 7 |

Партия 1:

| | 07 | 08 | 09 | 11 |
|---|---|---|---|---|
| Строк bash (`e2e.sh`) | 182 | 124 | 161 | 254 |
| Строк Gherkin | 107 | 65 | 51 | 94 |
| Прогон BDD локально | 14 с | 55 с | 103 с | 253 с |

Общий Java-код шагов — ~1650 строк на все четыре подпроекта (и дальше на остальные); bash-путь пишет свои
`ok`/`fail`, ожидания и разбор JSON в каждом подпроекте заново.

- **Читаемость.** Сценарий читается как требование («Orchestration times out, choreography waits»); bash — как
  программа (`wait_status "$orch" REJECTED 90 || fail …`). Gherkin-файл — документ для учебника и для ревью
  поведения без чтения кода.
- **Что печатает падение.** bash — одну строку `FAIL` (и хвост логов Compose); BDD — шаг сценария, ожидание с
  **последним увиденным значением** (статус, причина и история саги; последние строки лога; хвост
  `mt-broker-filter`) и HTML-отчёт с каждым шагом.
- **Очистка.** bash — `trap … EXIT` на весь скрипт; BDD — откат регистрируется в каждом шаге до поломки и
  выполняется после каждого сценария, даже упавшего: сценарии независимы и запускаются по одному (`--tags`, имя).
- **Стоимость.** Для bash нужен только `curl`/`kubectl`; BDD — JDK, Maven и первый прогон с загрузкой зависимостей
  (минута-две). Простые проверки (06, 26) на bash короче по коду, но не по чтению.
- **Повторное использование.** Шаги «Мастерской» (`OrderSteps`) общие для 06 и 19; `ComposeSteps`/`KubeSteps` —
  для всех. Остальные 14 подпроектов переводятся в основном фразами, а не кодом.
- **Чего BDD не делает.** Не поднимает окружение (это делают скрипты подпроекта), не заменяет unit- и
  интеграционные тесты, не ускоряет e2e: время прогона определяет окружение, а не язык.

## Уроки

- **REST Assured 5 не работает с Groovy 5** (Spring Boot 4): NPE в `RequestSpecificationImpl`; REST Assured 6.
- **JSON-отчёт Cucumber требует Jackson** (2 или 3) — без него раннер падает до первого сценария.
- **«Зелёный» пустой прогон хуже красного**: опечатка в имени подпроекта давала бы 0 из 0; `BddPreflight` и
  `failIfNoTests` Suite превращают её в ошибку с путём.
- **Время меряется вокруг вызова**, а не шага: иначе граница «503 за 5 с» включала бы инициализацию REST Assured.
- **Подъём стенда — общий скрипт** (`stack-up.sh`): иначе bash- и BDD-путь проверяли бы разные стенды.
- **Windows и командная строка.** JSON в аргументе `docker run curl` теряет кавычки (400 от сервиса) — тело идёт
  через stdin (`-d @-`); URL из `Location` и формы Keycloak уже закодированы — повторное кодирование REST Assured
  ломало вход (`urlEncodingEnabled(false)` в браузере шагов).
- **Сценарии независимы, кроме экспериментов.** 09 берёт для дубликата своего клиента вместо общего alice; 07
  логинит в каждом сценарии; 08 зависит от порядка (кэш → сбой → восстановление) — это свойство эксперимента, и
  фича говорит об этом явно.
- **Windows: какой `bash`.** Из Java просто `bash` — это bash из WSL (System32), он не знает путей `C:/…`;
  `Commands.bash()` берёт Git Bash (`EXEPATH`, `PATH`, `BDD_BASH`). И `\u` в комментарии Java — тоже escape
  Unicode: путь `<git>\usr\bin` в комментарии ломает компиляцию.
- **Вывод процесса — не в pipe.** Чтение вывода после `waitFor` вешает процесс, как только вывод больше буфера
  pipe (конфиг Kafka Connect); вывод идёт во временный файл.
- **Порядок сценариев с остановкой сервиса.** Остановленный сервис запускается после сценария, но готов не сразу:
  сценарий «без Forge» вынесен в `99-…feature` и идёт последним (как в bash).
- **Spotless переписывает код**: правка «по образцу текста» после форматирования может молча не примениться —
  правки проверяются (assert), а не надеются на совпадение.

## Соответствие: строка `ok` в bash ↔ сценарий

Правило: каждая проверка старого `e2e.sh` есть в Gherkin с той же силой (тот же код, заголовок, число, граница
времени). Где BDD проверяет больше — отмечено.

### 06-service-communication

| `e2e.sh` (`ok …`) | Сценарий (`06-service-communication/e2e/features`) |
|---|---|
| stack ready behind the gateway | `scripts/stack-up.sh` (общий для обоих путей) |
| v1: available only, Deprecation header (+ `X-Gateway: hephaestus`) | 01 «Version 1 is deprecated…»: 200, `available`=10, нет `onHand`, `Deprecation`, `X-Gateway: hephaestus` |
| v2: onHand/reserved/available (`grep onHand:10`) | 01 «Version 2 shows the whole stock»: 200, `onHand`=10 |
| v3: 400 | 01 «An unsupported version is refused»: 400 |
| POST /api/orders 201, GET … CONFIRMED | 02 «An order is confirmed…»: 201, GET по `Location` 200, `status`=CONFIRMED |
| availability 10 -> 8 | 02 там же: 10 до заказа (в bash — неявно), 8 после |
| out of stock: 409 insufficient-stock (назван SKU) | 02 «An article out of stock»: 409, в теле `"sku":"TONGS-01"` |
| unknown SKU: 422 | 02 «An unknown article»: 422 |
| internal reservation API: 404 at the gateway | 02 «The internal reservation API is hidden»: 404 |
| 503 inventory-unavailable with Retry-After in Ns (≤ 5) | 03: 503, `Retry-After: 5`, вызов ≤ 5 с; Inventory запускается обратно и при падении сценария |

### 10-outbox-saga

| `e2e.sh` (`ok …`) | Сценарий (`10-outbox-saga/e2e/features`) |
|---|---|
| stack ready | `scripts/stack-up.sh` (общий для обоих путей) |
| `<style>`: CONFIRMED | 01 Outline × 2 стиля: CONFIRMED ≤ 30 с |
| `<style>`: REJECTED at payment, no compensation needed | 02 «Over the credit limit…» × 2: REJECTED ≤ 30 с, reason «credit limit exceeded» |
| `<style>`: REJECTED at stock, payment refunded | 02 «Out of stock…» × 2: REJECTED, история содержит PaymentRefunded |
| `<style>`: REJECTED at delivery, stock released and payment refunded | 02 «Delivery fails…» × 2: REJECTED, StockReleased, PaymentRefunded; сбои снимаются и при падении |
| `<style>`: re-sent first message recognised as duplicate | 03 Outline × 2: счётчик дубликатов Payment растёт ≤ 15 с, заказ остаётся CONFIRMED |
| orders accepted (202) while Kafka is down | 04: оба заказа 202 (шаг заказа требует 202) |
| outbox holds N unsent publication(s) (≥ 2) | 04: ≥ 2 неотправленных публикаций в `event_publication` |
| both sagas completed after Kafka came back | 04: оба CONFIRMED ≤ 120 с; Kafka запускается и при падении сценария |
| orchestration: timeout at delivery -> REJECTED | 05: REJECTED ≤ 90 с, reason «timeout at step delivery» |
| choreography: still PENDING | 05: заказ хореографии всё ещё PENDING |
| choreography completed late; late delivery cancelled | 05: хореография CONFIRMED ≤ 60 с, у оркестрации в истории DeliveryCancelled |

BDD печатает историю саги только при падении (в сообщении ожидания), bash — всегда.

### 19-service-mesh

| `e2e.sh` (`ok …`) | Сценарий (`19-service-mesh/e2e/features`) |
|---|---|
| probe pods as gateway, ordering, drill; one outside the mesh | Background «the probes run as …» (поды с service account; вне mesh — свой namespace) |
| stock 200, availability 200, order 201, out of stock 409, internal API 404 | 01: те же пять кодов через ingress (`mesh.localtest.me`) |
| gateway, ordering, inventory pods: ambient redirection enabled | 02 «Every pod is in the mesh»: аннотация `ambient.istio.io/redirection=enabled` у всех |
| outside the mesh -> ordering: connection reset (STRICT) | 02: curl из пода вне mesh — `000` |
| outside the mesh -> gateway: 200 (PERMISSIVE edge) | 02: 200 |
| gateway GET stock (L7 allows): 200 | 03: 200 |
| gateway POST reservation (L7 denies): 403 | 03: 403 |
| drill GET stock via the Service (L7 denies): 403 | 03: 403 |
| drill -> pod:8081 faults (L4 allows): 200 | 03: 200 (`{inventory-v1}` — IP пода v1) |
| ordering -> pod:8081 (L4 denies): 000 | 03: `000` |
| ordering -> pod:8080, bypassing the waypoint (L4 denies): 000 | 03: `000` |
| route 100/0, 0/100, 100/0: v1 100 / v2 100 / v1 100 of 100 | 04: те же три шага через `scripts/route.sh`, ожидание до 30 с; маршрут возвращается 100/0 и при падении |
| GATE: retry attempts = 2 | 05: `spec.rules[0].retry.attempts` = 2 (сообщение GATE то же) |
| 100 reservations at 30 % faults: < 10 failed, ≥ 115 reached Inventory, waypoint retries > 0 | 05: те же три границы; сбои снимаются и при падении |

### 26-knative

| `e2e.sh` (`ok …`) | Сценарий (`26-knative/e2e/features`) |
|---|---|
| catalog-jvm / catalog-native from zero: cold s, then warm: warm s (warm < cold) | 01 Outline × 2: ноль подов ≤ 300 с, первый ответ 200, второй 200 и быстрее; времена печатаются |
| 50 concurrent connections: up to N pods (N > 1) | 02: fortio изнутри кластера, пик подов за 40 с > 1 |
| back to zero N s after the burst | 02: ноль подов ≤ 300 с |
| v2 got N of 100 requests (10–30) | 03: от 10 до 30 из 100 ответов с `"revision":"v2"`; сервис удаляется и при падении |
| candidate-catalog-rev… answers with v2 only | 03: тег-маршрут отвечает v2 |
| event e2e-…: forge-inspector woke from zero and logged it (Broker 202, pod created after the send) | 04: 202 от Broker, лог `inspected id=…` ≤ 180 с, под создан после отправки; при падении сообщение несёт хвост `mt-broker-filter` |

### 08-resilience

| `e2e.sh` (`ok …`) | Сценарий (`08-resilience/e2e/features/01-resilience.feature`) |
|---|---|
| stack ready: inventory -> toxiproxy -> supplier, redis | `scripts/stack-up.sh` |
| all live | Outline × 3 механизма: 200, source `live` |
| unknown offer: 404 everywhere | там же: 404 |
| latency: answered from the cache | Outline × 3: латентность 1500 мс → 200, source `cache`; toxic снимается после сценария |
| outage: breakers stopped calling the supplier (r4j ≤ 12, sccb ≤ 10, spring = 36) | Outline × 3: 12 запросов, каждый 200 из кэша; те же границы вызовов поставщика (колонки `bound`, `calls`) |
| nothing cached during the outage: 503 | там же: TONGS-01 → 503 |
| connection reset: answered from the cache | Outline × 3: reset_peer → 200 из кэша |
| recovered: live again | Outline × 3: поставщик здоров, 11 с, 200 `live` |

Таблицу времени и числа вызовов по механизмам bash печатает в конце; BDD — нет (HTML-отчёт показывает шаги).
Сценарии 08 зависят от порядка (кэш → сбой → восстановление) — это свойство эксперимента, а не BDD; описание
фичи говорит об этом явно.

### 07-security

| `e2e.sh` (`ok …`) | Сценарий (`07-security/e2e/features`) |
|---|---|
| stack ready (Keycloak healthy, services ready) | `scripts/stack-up.sh` (готовность Ordering/Inventory — изнутри сети Compose) |
| anonymous /api/stock: 401 | 01: 401 |
| anonymous /me as a page: 302; as a fetch: 401 | 01: `Accept: text/html` → 302, без него → 401 |
| login alice/bob/admin via Keycloak form (PKCE S256), /me shows the user | 02 Outline × 3: редирект на Keycloak с `code_challenge_method=S256`, форма, код обратно в gateway, без `error`, `/me` = user, cookie `XSRF-TOKEN` |
| v1: available only, Deprecation; v2; v3: 400 | 02 «API versions…» как в 06, но с сессией alice |
| POST without CSRF header: 403 | 02: 403 |
| POST /api/orders 201, own order CONFIRMED | 02: 201, заказ CONFIRMED для alice |
| availability 10 -> 8 | 02: 8 для alice |
| out of stock: 409; unknown SKU: 422; internal API: 404 | 02 «Business errors…»: 409 с SKU, 422, 404 |
| bob POST 403; bob GET alice's order 404; admin GET 200; admin POST 403 | 03: те же четыре кода в одном сценарии |
| Inventory without token: 401 | 04: 401 (curl в сети Compose) |
| alice's token at /api/reservations: 403 | 04: токен `shop-cli` (password grant) → 403 |
| service token at /api/reservations: 201; at Ordering: 401 | 04: client credentials → 201 у Inventory, 401 у Ordering (audience) |
| 503 with Retry-After in ≤ 5 s | 05: 503, `Retry-After: 5`, ≤ 5 с; Inventory запускается и при падении |
| logout: session gone, API 401 | 05: POST /logout 200, затем 401 |

BDD логинит пользователя в каждом сценарии заново (сценарии независимы; вход ~1 с); bash — один раз на весь скрипт.

### 09-events-kafka

| `e2e.sh` (`ok …`) | Сценарий (`09-events-kafka/e2e/features`) |
|---|---|
| stack ready | `scripts/stack-up.sh` |
| order -> OrderPlaced -> notification | 01: alice уведомлена 1 раз ≤ 30 с |
| 5 orders of one customer notified in order | 01: 5 уведомлений erin в порядке заказов |
| notified after retries in ≥ 3 s | 02: 2 сбоя, уведомление ≤ 30 с и не раньше 3 с после заказа |
| retries -> DLT -> fixed -> replayed -> notified; carol was not blocked | 02: carol уведомлена, bob — нет через 9 с; после исправления и replay (≥ 1) bob уведомлён |
| same eventId twice: one notification, duplicate counted | 02: dora, повторная публикация, счётчик дубликатов растёт, уведомление одно (свой клиент, без зависимости от сценария 1) |
| 3 instances, partitions one each | 03: 3 экземпляра, 3 разные партиции |
| 5 instances: 2 idle | 03: 2 экземпляра без партиций; группа возвращается к 1 и при падении |
| share group: ≥ 30 events over ≥ 4 of 5 members | 03: те же границы; share-группа удаляется после сценария |

### 11-observability

Сага — те же сценарии и шаги, что в 10 (`SagaSteps`); сверху `TelemetrySteps`.

| `e2e.sh` (`ok …`) | Сценарий (`11-observability/e2e/features`) |
|---|---|
| stack ready (… Grafana) | `scripts/stack-up.sh` (четыре сервиса и Grafana) |
| `<style>`: CONFIRMED; one trace with spans of all four | 01 Outline × 2: CONFIRMED, ровно одна трасса в Tempo, в ней delivery, inventory, ordering, payment |
| REJECTED at payment; the rejection is one trace | 01 Outline × 2: причина, одна трасса (ordering, payment) |
| REJECTED at stock / at delivery; duplicate | 01 Outline × 2 каждый — как в 10 |
| orders accepted while Kafka is down; outbox ≥ 2; both completed; one trace each | 02: как в 10 и обе трассы целые после повторной отправки из outbox |
| timeout at delivery → REJECTED; timeout inside the trace; choreography PENDING; late completion | 02: те же проверки; спан `saga timeout` в единственной трассе заказа |
| Loki finds ordering's logs by trace id | 02: логи ordering в Loki по trace id оркестрации |
| saga and outbox metrics in Prometheus | 03: три запроса PromQL с непустым результатом |
| Grafana: dashboard Saga and alert rule Outbox backlog | 03: uid `hephaestus-saga`, правило «Outbox backlog» |

### 13-modular-monolith

| `e2e.sh` (`ok …`) | Сценарий (`13-modular-monolith/e2e/features/01-strangler-fig.feature`) |
|---|---|
| monolith, forge-service, supplier, Kafka, two databases up | `scripts/stack-up.sh` |
| cut over at …; generator finished | один сценарий: `before`, бот, генератор 2/с на 60 с, через 30 с `cutover`, генератор без ошибок |
| (drain) | `drain` с тем же `DRAIN_TIMEOUT=180` |
| local forge decommissioned (smith API 410) | `decommission`, `GET /api/work-orders` → 410 |
| reconciliation; work orders on both sides > 0 | `reconcile.sh` (`WAIT_S=120`) с кодом 0; work orders в обеих базах > 0 |

Шаги гоняют проектные `cutover.sh`/`reconcile.sh` и `traffic.jar` (бот и генератор — фоновые процессы, гасятся
после сценария). Gherkin здесь — сценарий эксперимента, а не набор независимых проверок.

### 14-contracts-grpc

| `e2e.sh` (`ok …`) | Сценарий (`14-contracts-grpc/e2e/features`) |
|---|---|
| stack up | `scripts/stack-up.sh` |
| schemas registered, rule BACKWARD | 01: правило `forge.requests-value` содержит BACKWARD |
| IRON-01 x5 accepted at 6000 cents, 3 days | 01: ACCEPTED, 6000, 3 |
| work order done, order READY | 01: work order найден, start/complete 200, READY ≤ 30 с |
| MITHRIL-01 REJECTED: material not deliverable | 02: REJECTED ≤ 30 с с причиной |
| FOO REJECTED at once: unknown material | 02: сразу REJECTED с причиной |
| stock order HAMMER-01 READY | 02: сразу READY |
| Forge stopped: REJECTED, quote unavailable | 02: forge-service остановлен (и запускается после), REJECTED с причиной |

### 15-cdc-debezium

Сценарии 14 (01, 02) плюс `03-cdc.feature`:

| `e2e.sh` (`ok …`) | Сценарий |
|---|---|
| stack up; connector RUNNING | `scripts/stack-up.sh` регистрирует коннектор (оба режима) |
| Connect flushes offsets every 10000 ms | 03: задача коннектора RUNNING, `offset.flush.interval.ms=10000` |
| connector task still RUNNING after the traffic | 03: после двух заказов и 15 с — RUNNING |
| each quoted order: exactly one record, no tombstone | 03: у каждого заказа сценария ровно одна запись на `cdc.forge.requests` |
| outbox cleaned up / modulith: no outbox rows | 03: `ordering.outbox` пуста (в обоих режимах; CI — матрица режимов) |

### 16-cqrs-event-sourcing

| `e2e.sh` (`ok …`) | Сценарий (`16-cqrs-event-sourcing/e2e/features`) |
|---|---|
| stack up; schemas BACKWARD | `scripts/stack-up.sh`; 01: правило BACKWARD |
| IRON-01 x5 accepted at 6000 cents, 3 days | 01: ACCEPTED, 6000, 3 |
| work order done by anna (second smith: 409), READY | 01: без кузнеца 400, anna 200, brokk 409, complete, READY |
| projections at the journal head, no errors | 01: workshop-board, smith-load, stock-ledger, lag 0, без ошибок |
| smith-load: anna has 1 done | 01: `read.smith_load` — 1 |
| ledger = journal fold; before the first order: 20 | 01: ledger = fold на «сейчас + 1 мин» по часам БД; до первого заказа 20 |
| MITHRIL / FOO / HAMMER / without Forge | 02: как в 14 |
| each quoted order: exactly one request record | 03: по одной записи на `es.forge.requests` |

Часы БД читаются как epoch (`extract(epoch …)`), а не `to_char` с кавычками: кавычки в командной строке Windows
теряются (урок партии 1).

### 17-workflow-orchestration

| `e2e.sh` (`ok …`) | Сценарий (`17-workflow-orchestration/e2e/features`) |
|---|---|
| CONFIRMED; RESERVED, SCHEDULED; waits at step receipt | 01: счастливый путь, live-вид CONFIRMED на шаге receipt |
| REJECTED: credit limit / out of stock TONGS-01 / no courier | 01: три отказа с компенсациями |
| one order for one key | 01: дважды с одним Idempotency-Key |
| timeout at step delivery; cancel, release, refund | 02: Delivery остановлен → PENDING, после старта — REJECTED (`02-…` с остановкой сервиса) |
| CANCELLED while the payment was in flight | 02: отмена при Payment, отвечающем через 6000 мс |
| RECEIVED; reminders 10/15 s, CLOSED at 20 s; digest | 03: получение, напоминания, автозакрытие, дайджест по расписанию |

Короткие интервалы напоминаний задаёт `scripts/stack-up.sh` (`ORDERS_RECEIPT_*`, `ORDERS_DIGEST_OLDER_THAN`).

### 18-fast-startup

| `e2e.sh` | Сценарий (`18-fast-startup/e2e/features/01-catalog-api.feature`) |
|---|---|
| E2E OK для jvm, aot, aot-spring, native | тот же feature-файл на каждый вариант: CI-цикл `stack-up.sh <variant>` + `run.sh` |
| поток API: категория, Idempotency-Key, ETag/304, merge patch, поиск | 01: «The catalog API» |
| ошибки — problem+json; `/catalog-api.yaml` | 01: неизвестный товар 404, спецификация 200 |

### 25-crossplane

На kind, `kubectl` из шагов (`PlatformApiSteps`); манифесты — через stdin, без JSON в командной строке.

| `e2e.sh` (`ok …`) | Сценарий (`25-crossplane/e2e/features/01-platform-apis.feature`) |
|---|---|
| XRDs Database and App established; App catalog Ready; ingress 200 | «The team's App from Git …» |
| second App Ready; replicas 2; drift; delete → всё убрано | «An App made here …» (App удаляется и в `@After`) |
| huge / medium + 16 rejected | «Invalid input never reaches a composition» (`--dry-run=server`) |

Масштабирование — повторный `apply` с новым `replicas`, а не `patch` с JSON (урок 07 про кавычки).

### 27-backstage

Порт `scripts/e2e.py` в `PortalSteps`: Gateway с заголовком Host, гостевой токен.

| `e2e.py` (`ok …`) | Сценарий (`27-backstage/e2e/features/01-portal.feature`) |
|---|---|
| healthcheck | Background |
| все Components подпроектов | «The catalog knows every subproject» |
| TechDocs 26-knative | «TechDocs are built …» |
| dry-run: App = фикстура, Component, impact-файл; Bad_Name отклонён | два сценария шаблона `new-app` |
| Kubernetes plugin видит поды 02 | «The Kubernetes tab …» |

YAML шаблона и фикстур читает `snakeyaml-engine`, который уже приходит с fabric8: `jackson-dataformat-yaml` тянет
вторую мажорную версию (3.x против 2.10), и enforcer `DependencyConvergence` её не пропускает.

### 30-polyglot-persistence

Compose; шаги `ShopSteps`, порты трёх сервисов — из `compose.yaml`.

| `e2e.sh` (`ok …`) | Сценарий (`30-polyglot-persistence/e2e/features`) |
|---|---|
| свойства по категориям, поиск по диапазону, неверное отклонено | 01 Outline × 2 (PostgreSQL, MongoDB): клинок в диапазоне и вне его; доспех с клинком — 400 |
| цена с историей, старая версия — 412 | 01 Outline × 2: двое правят одну цену, второй узнаёт, что карточка изменилась |
| корзина: 2 штуки, срок жизни, удаление | 02: 50 человек одновременно; срок 30 минут, по его истечении корзина пуста |
| новое изделие находится ≤ 10 с, удалённое пропадает | 03 Outline × 4: имя, вторая половина слова, опечатка, форма слова; удаление |
| карточки MongoDB не попадают в поиск | 03: второе изделие с тем же именем найдено, первое — нет |
| контрольные суммы, столбцы топика, настоящий tombstone | только в bash: это внутренности, а не поведение для читателя |

Полчаса ожидания заменяет `pexpire 1`: Valkey в конце срока делает то же самое. «Не попало в поиск» нельзя
проверить ожиданием: сценарий кладёт следом второе изделие и ждёт его, тогда у первого точно было время дойти.

### 20-progressive-delivery и 21-supply-chain-secrets: частичный перевод

Dmitry решил переводить частично: в Gherkin — поведение системы, в bash — устройство стенда. Bash-e2e остаётся
полным, в CI оба пути идут подряд. Механика (probe-поды, сбои, k6, Prometheus, alert-sink, OpenBao, Kyverno) не
дублируется в Java: шаги вызывают функции `scripts/lib.sh` подпроекта через `SubprojectLib` — функция и аргументы
передаются позиционными параметрами `bash -c`, без кавычек. Проверки 21, нужные обоим путям, вынесены из `e2e.sh` в
`lib.sh` (`client_credentials_code`, `order_as_alice`, `https_check`, `audit_report_fails`, `bao_restart`, …).

| 20: `e2e.sh` (`ok …`) | Сценарий |
|---|---|
| stock, availability, order; Rollouts Healthy; route 100 % stable | 01: «The service answers …» |
| v2 stable; canary 10/30/60; analysis Successful | 01: «A good Inventory release …» |
| v3 aborted; route stable; v2 answers | 01: «A bad Inventory release …» |
| preview Job passed, active Service switched | 01: «An Ordering release …» |
| page alert fired and resolved | 02: «The page alert fires and resolves» |
| waypoint metrics in Prometheus; inner loop | только bash (инфраструктура, замер цикла разработки) |

| 21: `e2e.sh` (`ok …`) | Сценарий |
|---|---|
| client credentials 200; alice ordered 201; HTTPS 200 | 01 |
| signed admitted; unsigned, foreign key, CRITICAL, foreign registry denied; tag pinned / moved | 02 |
| Audit in supply-audit + policy report | 02: «Outside 21 …» |
| OpenBao restarted, unsealed, same values | 03 |
| init, digests, ExternalSecrets Ready, init container, kubectl debug, re-sync IfNotExists/CreatedOnce, gate-declarative a–f | только bash (устройство стенда) |

`bao_restart` в `e2e.sh` вызывается не в `$( )`: функция меняет port-forward, и вызывающая оболочка должна знать новый.
Релизы 20, оставленные сценариями, возвращаются к манифестам один раз — в `@AfterAll`.

