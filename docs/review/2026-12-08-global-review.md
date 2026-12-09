# Глобальное ревью Hephaestus — отчёт

Дата: 2026-12-08/09. Копия: `main` 3a1cd34 (после #49). Дизайн: `docs/superpowers/specs/2026-12-08-global-review-design.md`.
Фаза A — `docs/review/phase-a.txt` (сканер, 51 кандидат), секреты — `docs/review/secrets-scan.md`, отчёты слоёв —
`docs/review/layers/B1…B9.md`, пробелы CNCF — раздел ниже.

## Резюме

- **Critical — 0.** **Important — 26** (29 у рецензентов, 3 дубля между слоями), **Minor — 72**.
- Самое серьёзное — **тихая потеря данных** при обычных сбоях: потребители саги 10/11 пропускают сообщение после ~3 с
  повторов; в 15 outbox-записи до создания слота не публикуются никогда; реестр схем на платформе теряет схемы при
  рестарте пода.
- **Секретов в истории нет**; учебные пароли 07 и 15 — известное «до 21» (ADR-0030).
- Правило «снимок плюс сквозные дефекты»: ранние подпроекты не подтягивались к поздним приёмам; сквозные дефекты
  помечены и собраны в темы.
- Метка **[проверено]** — агент перечитал место в коде и подтвердил; **[рецензент]** — подтверждено только
  рецензентом (нужен прогон или не перепроверялось).

## Темы исправлений (Important)

### T1. Сообщения и данные теряются при сбоях

| # | Где | Что | Статус |
|---|---|---|---|
| 1 | 10, 11 — `*/messaging/KafkaErrorHandling.java:19` (8 сервисов) | `DefaultErrorHandler(FixedBackOff(1000, 3))` без recoverer: после ~3 с любого сбоя (failover БД, пул) запись логируется и пропускается, offset фиксируется — заказ висит PENDING, компенсация (RefundPayment) не случается никогда. Противоречит ADR-0001/0003 «ни потерь». Фикс: неограниченный/экспоненциальный backoff для временных ошибок + DLT, как в 13–16. СКВОЗНОЙ | [проверено] |
| 2 | 15 — `connect/ordering-outbox.json:14`, `k8s/app/connect.yaml:97`, `OutboxCleanup` | `snapshot.mode: no_data`: заказы, принятые до создания слота (окно между готовностью Ordering и коннектором; пересоздание слота), не публикуются никогда, через 1 ч очистка удаляет единственную копию. Окно признано в комментарии манифеста, но не закрыто. Фикс: `snapshot.mode: initial`/`when_needed` (потребитель идемпотентен) | [проверено] |
| 3 | 15, 16 на платформе — Apicurio in-memory + регистрация схем только хуком Sync Argo | рестарт пода реестра стирает схемы, перерегистрации нет до следующего sync → новые поды не (де)сериализуют Avro. Фикс: SQL-хранилище (CNPG) или KafkaSQL | [проверено: хук] |
| 4 | 11 — `OutboxRelay.java:23-24`, `docs/architecture.md:22-23` | утверждение «порядок сообщений заказа сохраняется и после сбоя» ложно: повторную отправку делает resubmitter раз в 10 с, новое сообщение обгоняет старое. Фикс: исправить формулировку (порядок восстанавливает память компенсаций участников) | [проверено] |

### T2. Внешние побочные эффекты и идемпотентность

| # | Где | Что | Статус |
|---|---|---|---|
| 5 | 16 — `forge-service/.../WorkOrders.java:80-134`; сквозное (B9: тот же приём в 13–15) | вызов поставщика внутри транзакции команды: при `ConcurrencyConflict`/откате `StockReceived` теряется, материал заказывается снова; транзакция держит xid → лаг всех проекций. Фикс: поставщик вне транзакции, запись поступления — отдельной короткой транзакцией (или ключ идемпотентности) | [проверено] |
| 6 | 06, 07 — `OrderService.java:47` + `ProblemDetailsAdvice` (503 + Retry-After) | на каждый запрос новый `orderId`: таймаут чтения → 503 с Retry-After → повтор клиента создаёт вторую резервацию, первая — сирота без API освобождения. Не описано в learning-notes. Фикс: `Idempotency-Key` на `POST /api/orders` (как в 02) или хотя бы документировать путь. СКВОЗНОЙ | [проверено] |
| 7 | 14, 15 — `forge-service/.../Quotes.java:74` | срок котировки проверяется в момент потребления заявки, а не принятия заказа: задержка доставки (relay после рестарта, Connect down) отклоняет заказ, принятый вовремя. Фикс: время принятия в `WorkOrderRequest` (опциональное поле, BACKWARD) | [проверено] |

### T3. Входные данные и бизнес-правила

| # | Где | Что | Статус |
|---|---|---|---|
| 8 | 13 — `modular/.../ordering/internal/OrderService.java:40-63` | заказ не валидируется: `quantity` ≤ 0 **увеличивает** склад (`on_hand - (-5)`); `material = null` навсегда блокирует decommission (Strangler Fig не завершить); `&` в material ломает XML поставщику → вечные повторы; после cutover блокирует партицию на 5 мин. Фикс: валидация (400), экранирование XML, 4xx → постоянный отказ | [проверено] |
| 9 | 17 — `OrderWorkflowImpl.java:146, 198-214` | отмена во время компенсаций отклонённой саги принимается (202) и игнорируется; заказ REJECTED — против собственного контракта (`OrderWorkflow.java:46`). Фикс: статус `REJECTING` до компенсаций | [проверено] |

### T4. Таймауты удалённых вызовов

| # | Где | Что | Статус |
|---|---|---|---|
| 10 | 07 — токен client credentials, JWKS, gateway code exchange | клиенты Spring Security строят свой `RestClient` без таймаутов: зависший Keycloak вешает `POST /api/orders` вместо 503 за 2 с. Фикс: клиенты токена/JWKS с таймаутами + тест с «спящим» Keycloak | [рецензент: нужен прогон] |
| 11 | 06, 07 — `gateway/src/main/resources/application.yaml` | у Gateway нет таймаутов к бэкендам — против правила 06 «без read timeout поток висит вечно». Фикс: connect/read timeout клиента SCG MVC | [проверено: нет настроек; дефолт SCG — прогон] |

### T5. CI

| # | Где | Что | Статус |
|---|---|---|---|
| 12 | `.github/workflows/19-service-mesh.yml`, 20 | у 19 нет job, сохраняющего кеш Maven, 20 восстанавливает отсутствующий кеш → весь граф из Central, 429. Фикс: `save: "true"` + `resolve-plugins` в verify 19 | [проверено] |
| 13 | `.github/workflows/20-progressive-delivery.yml` | 20 собирает образы 19 из исходников, но не запускается на `pom.xml`/`.mvn`/`mvnw` → обновление Spring Boot (Renovate) ломает запросы анализа/SLO незаметно. Фикс: пути как у 19 | [проверено] |

### T6. Скрипты: повторный запуск и проверки, которые не проверяют

| # | Где | Что | Статус |
|---|---|---|---|
| 14 | 13 `scripts/e2e.sh` | повторный запуск на стенде с `KEEP_STACK=true` (так советует start.md) падает: decommission сохранён. Фикс: `compose down -v` перед `up` (как 16/17) | [рецензент] |
| 15 | 13 `scripts/live.sh` | работает один раз на развёртывание; start.md молчит. Фикс: проверка `cutover.sh state` с понятным сообщением | [рецензент] |
| 16 | 14 `scripts/register-schemas.sh` (= compose `schema-init`) | не идемпотентен: второй `up` сохранённого стенда падает на schema-init. Фикс: проверка версии как в 15 (B6 I-3 = B7 I3) | [рецензент] |
| 17 | 12 `scripts/peak.sh:55-58` | `total_lag` при ошибке чтения даёт 0 → проверка лага проходит, когда лаг неизвестен. Фикс: проверять статус команды | [проверено] |
| 18 | 11 `scripts/e2e.sh` | `curl -fs \| grep -q` по трассе Tempo: `grep -q` закрывает канал, curl падает с SIGPIPE → проходящая проверка падает (флейк). Фикс: тело в переменную, потом grep | [рецензент] |
| 19 | 14, 15, 16 compose `schema-init` и др. (фаза A, 7 подтверждено B7) | ожидания, которые при неудаче молча идут дальше (`for … && break; …; done; дальше`) — curl 52 вместо «реестр не поднялся». Фикс: явный провал после цикла / healthcheck + `service_healthy`. СКВОЗНОЙ | [проверено: 15] |

### T7. Документация против кода (учебник повторил бы)

| # | Где | Что | Статус |
|---|---|---|---|
| 20 | 01 `docs/start.md:18` | команда «сетевые тесты» запускает ноль тестов (excludedGroups не переопределяется) | [рецензент] |
| 21 | 01 `docs/start.md:14` | шаг форматирования завязан на точную версию JDK автора | [рецензент] |
| 22 | 15, 16 `contracts/released/README.md:3` | обещана проверка proto (`check-proto.sh`, `buf breaking`), которой в 15/16 нет. СКВОЗНОЙ | [проверено: 15] |
| 23 | 15 `pacts/README.md:5` | ссылка на несуществующий `scripts/breaking-change.sh` | [проверено] |
| 24 | `docs/adr/0002-…:40` | CPU-триггер Ordering в ADR (Utilization 60 %) не совпадает с манифестом (AverageValue 300m) | [рецензент] |
| 25 | `docs/adr/0004-…:35` | ADR называет системное свойство, которое симуляция Gatling не читает (`-DpeakRate`) | [рецензент] |
| 26 | `platform/apps/values-full.yaml`, 05 `docs/start.md` | профиль `full` обещает 8–10 ГБ, а включает теперь и 13–21 → на ВМ 10–12 ГБ не встаёт. Фикс: исправить цифры или профиль `all` | [рецензент] |

## Minor (72)

По слоям, полностью — в `docs/review/layers/`: B1 6 · B2 10 · B3 7 · B4 7 · B5 14 · B6 9 · B7 7 · B8 8 · B9 4.
Характерные: тесты, которые не могут упасть (PaymentIT 10/11, проверки «отсутствия» без ожидания), тест на
настенных часах в CI (01), `toLowerCase()` без `Locale.ROOT`, `/actuator/runtime` с аргументами JVM без
аутентификации (03), XML строкой (13, 16), джобы CI без таймаута (13 checks, 15 publish-connect), `latest` у
kafka-ui (09–11). Исправляются по желанию.

## Предлагаемый порядок PR

1. **T1 + T2** — данные и побочные эффекты (10/11, 15, Apicurio, 16, 06/07, 14/15) — самое важное, по PR на подпроект
   или пару.
2. **T3 + T4** — валидация 13, отмена 17, таймауты 06/07.
3. **T5 + T6** — CI 19/20 и скрипты (один PR «скрипты: повторный запуск и явные провалы»).
4. **T7** — документация (один PR).
Каждый PR — обычный цикл (план, исполнение, финальное ревью); Minor — попутно в тех же файлах, если дёшево.
## Пробелы Cloud Native (фаза C)

Источник: `cncf/landscape` (`landscape.yml`, клон 2026-12-08), проекты уровней graduated (*) и incubating — 79.
Подкатегория покрыта, если в монорепо используется её проект CNCF.

### Покрытые подкатегории (что у нас)

| Подкатегория | У нас (подпроект) |
|---|---|
| Application Definition & Image Build | Helm* (05, платформа), Buildpacks* (03) |
| Continuous Integration & Delivery | Argo* — Argo CD, Rollouts (05, 20) |
| Database | CloudNativePG (05, платформа) |
| Streaming & Messaging | Strimzi (09+, платформа) |
| Observability | OpenTelemetry*, Prometheus* (11, 20) |
| Remote Procedure Call | gRPC (14+) |
| Scheduling & Orchestration | Kubernetes*, KEDA* (12) |
| Service Mesh / Service Proxy | Istio* (19, 20), Envoy* (Envoy Gateway, waypoint) |
| Security & Compliance | Kyverno*, cert-manager*, Keycloak (07, 21), in-toto* (аттестации 21) |
| Coordination, Container Runtime, Network | etcd, CoreDNS, containerd, CNI — внутри kind (не кандидаты) |

### Непокрытые подкатегории

Chaos Engineering (Chaos Mesh, Litmus) · Feature Flagging (OpenFeature) · Continuous Optimization (OpenCost) ·
Key Management (SPIFFE*, SPIRE*) · Container Registry (Harbor*, Dragonfly*) · Inference (KServe) ·
Automation & Configuration (KubeEdge*, Cloud Custodian, …) · Cloud Native Storage (Rook*, Longhorn, CubeFS*) ·
API Gateway (Emissary — заменитель Envoy Gateway/Spring Cloud Gateway, исключён).

### Дополнения внутри покрытых подкатегорий (письменное обоснование)

Не заменяют нашу технологию, а добавляют новую способность: **Knative*** (serverless, scale-to-zero, eventing на
CloudEvents*) и **Crossplane*** (инфраструктура как ресурсы K8s) рядом с Kubernetes/KEDA; **Dapr*** (строительные
блоки рантайма через sidecar) и **Backstage** (портал разработчика) рядом с Helm; **OpenFGA** (тонкая авторизация,
модель Zanzibar) и **Falco*** (обнаружение в рантайме) рядом с Keycloak/Kyverno. Заменители (Flux, Tekton, Linkerd,
Cilium, NATS, OPA, Jaeger, Thanos, Contour, Emissary) исключены по решению Dmitry.

### Короткий список (ранжирован)

Критерии: пробел · спрос DACH (вакансии/собеседования Java- и платформенных ролей) · посадка на домен и подпроекты ·
стоимость (ноутбук, kind).

| # | Кандидат | Пробел | Спрос DACH | Посадка на Hephaestus | Стоимость |
|---|---|---|---|---|---|
| 1 | **OpenFeature** (+ flagd) | Feature Flagging | высокий (trunk-based, A/B) | Java SDK в сервисах 19/20; флаг вместе с canary Rollouts 20 | низкая |
| 2 | **Chaos Mesh** | Chaos Engineering | средний–высокий (SRE) | ADR-0005 прямо называет Chaos Mesh/Litmus следующим шагом; сбои 08/19 из Toxiproxy — в кластер | средняя |
| 3 | **Backstage** | портал разработчика (platform engineering) | высокий в платформенных командах | каталог 22 подпроектов, TechDocs из `docs/` — мост к учебнику | средняя (Node) |
| 4 | **Crossplane*** | инфраструктура как API | высокий (platform engineering) | composition «БД + топик + секрет» для нового сервиса через provider-kubernetes/helm, без облака | средняя |
| 5 | **Knative*** + CloudEvents* | serverless, scale-to-zero, eventing | средний | быстрый старт 18 (AOT/native) + scale-to-zero; события мастерской как CloudEvents | средняя–высокая |
| 6 | **OpenFGA** | тонкая авторизация | средний, растёт | «кто видит какой заказ/наряд» поверх Keycloak 07/21; Java SDK | низкая |
| 7 | **Dapr*** | runtime building blocks | средний (часто в Microsoft-стеке) | pub/sub, state, workflow через sidecar — сравнение с нашими Spring-реализациями | средняя |
| 8 | **SPIFFE/SPIRE*** | идентичность workload'ов | низкий–средний | Istio уже выдаёт SPIFFE ID; SPIRE — явная выдача вне mesh | средняя |
| 9 | **Falco*** | обнаружение в рантайме | средний (security) | дополняет допуск Kyverno 21; на Docker Desktop/WSL2 драйвер eBPF под вопросом | риск |
| 10 | **Harbor*** | registry со сканированием | средний | заменил бы локальный registry + Trivy 21; тяжёлый | высокая |

Вне ранжирования (не CNCF): **Quarkus** — отложен в 18 как отдельный подпроект.

Рекомендация агента (5): OpenFeature, Chaos Mesh, Backstage, Crossplane, Knative — по одному на каждую крупную
дыру (поставка фич, устойчивость, платформа для разработчиков, инфраструктура как API, serverless).
