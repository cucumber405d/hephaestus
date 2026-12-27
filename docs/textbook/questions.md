# Вопросы для учебника

Цель Hephaestus — разобрать проект по косточкам и собрать из него учебник по Java, Cloud, Kubernetes, GitHub Actions,
Argo CD и другим DevOps-технологиям. Здесь собираются вопросы, которые возникли по ходу работы (раздел «Заданные»,
с короткими ответами и ссылками на код), и вопросы, которые читатель скорее всего задаст (раздел «Ожидаемые») —
это план будущих глав. Имена сущностей — по-английски, с пояснением при первом упоминании.

## Заданные

### GitHub Actions

**Q: Перезапускаются ли после merge все jobs на GitHub?**
Нет. При `push` в `main` (merge — тоже push) запускаются только те workflow (файл в `.github/workflows/`, описывающий
конвейер), у которых фильтр `on.push.paths` совпал хотя бы с одним изменённым файлом. Изменение общего файла
(`publish-image.yml`, корневой `pom.xml`, `.mvn/**`, `mvnw`) запускает почти все workflow сразу — побочный эффект:
Maven Central отвечает `HTTP 429` (rate limit, слишком много запросов) части раннеров.
См. `.github/workflows/15-cdc-debezium.yml`, блок `on:`.

**Q: Где в workflow определены `paths`?**
В блоке `on:` — отдельно для `push` (с `branches: [main]`) и `pull_request`. `**` — любые файлы и подкаталоги.
`workflow_dispatch` — ручной запуск (`gh workflow run`) без фильтров.

**Q: Как связаны файл workflow и граф на странице run?**
Каждая плашка — job (задача на отдельном раннере, runner — виртуальная машина GitHub). Стрелки — поле `needs:`
(job ждёт другие). Рамка «Matrix» — `strategy.matrix`: один job размножается по значениям (например,
`mode: [debezium, modulith]` → 2 job). Jobs без `needs` стартуют сразу и параллельно. `if:` пропускает job
(например, `publish` только при push в main — поэтому в PR он «skipped»).

**Q: Как следить за проверками PR из терминала?**
`gh pr checks --watch` (ждёт, пока все checks завершатся); `--fail-fast` — выйти при первом падении.
Отдельный run: `gh run watch <id> --exit-status`; лог упавших шагов: `gh run view <id> --log-failed`.

**Q: Что означает «-» в статусе check (например, `08-resilience/publish (pull_request)`)?**
Skipped — job пропущен, не ошибка. У `publish` стоит `if: github.event_name == 'push' && github.ref ==
'refs/heads/main'`: в PR условие ложно. Значки `gh pr checks`: `✓` прошёл, `X` упал, `*` идёт или в очереди,
`-` пропущен (`if:` ложно или не выполнился job из `needs`).

**Q: Кто запустил workflow — человек или push?**
На странице run написано событие и автор: «Commit 2de88df pushed by …» — запуск по `push` (merge PR — тоже push в
main). Ручной запуск помечен `workflow_dispatch`, перезапуск — номером попытки (attempt). Изменение общего файла
из `paths` (например, `publish-image.yml`) запускает сразу почти все workflow.

**Q: Пропущенный («-») job ещё может выполниться?**
В этом run — нет: `if:` вычисляется один раз; `gh run rerun` в PR тоже не поможет (событие то же). `publish`
выполнится в новом run, который создаёт push в main после merge. Исключение: job пропущен из-за упавшего job в
`needs` — после `gh run rerun --failed` он может пойти.

**Q: Что такое `publish` в имени check?**
Имя job — ключ в блоке `jobs:` workflow подпроекта. Он вызывает reusable workflow (переиспользуемый workflow,
`on: workflow_call`) `publish-image.yml`: Jib (Maven-плагин, собирает образ без Dockerfile) собирает образ и
пушит в GHCR (GitHub Container Registry) с тегами `sha-<7>` и `latest`; эти образы потом разворачивает Argo CD.
Имя check: `<имя workflow>/<имя job> (<событие>)`.

**Q: «18» в PR — это порядковый номер?**
Да: issues и pull requests в репозитории нумеруются одной общей последовательностью.

**Q: `HTTP 429` от Maven Central — только из-за наших параллельных сборок? Есть ли limiter?**
Нет. Maven Central (Sonatype) ограничивает запросы по IP; GitHub-hosted runners делят пул IP со всеми
пользователями GitHub, так что лимит набирается и нашими параллельными workflow, и чужими сборками; в 2026 Sonatype
ужесточил лимиты для неаутентифицированного доступа. Свой limiter не поможет — лимит на стороне Central. Меры:
кэш `~/.m2` (`setup-java` `cache: maven`, уже есть), меньше одновременных запусков, повторы Maven Resolver на
429/503 с `Retry-After`, repository manager (Nexus, Artifactory, Reposilite) как прокси — рекомендация Sonatype.
См. https://central.sonatype.org/faq/429-error/

**Q: При 429 просто ждать? В какое время суток 429 меньше?**
Перезапускать упавшие jobs с паузой (`gh run rerun --failed <id>`, можно циклом). Публичной статистики 429 по часам
у Maven Central нет; оценка: больше всего сборок в будни ~15:00–23:00 CET (пересечение Европы и США), меньше —
ночью/утром CET и в выходные. Но наш 429 в основном самодельный: изменение общего файла запускает ~15 workflow
разом. Постоянное решение — повторы Maven Resolver на 429 в CI (отдельный PR в спокойное время: файл общий).

**Q: Как называется механизм, который отвечает 429?**
Rate limiter (ограничитель частоты запросов), механизм — rate limiting, синоним throttling. Ответ сверх лимита —
`429 Too Many Requests` (RFC 6585), часто с `Retry-After`. Алгоритмы: token bucket, leaky bucket, fixed / sliding
window. Стоит обычно в API gateway, балансировщике, CDN. Клиенту: retry with exponential backoff and jitter,
уважать `Retry-After`, client-side rate limiter (например, Resilience4j `RateLimiter`). Рядом: quota (лимит на
длинный период), load shedding (сброс нагрузки, обычно 503), backpressure (сигнал «медленнее» в потоках).

**Q: Если другой job ещё крутится, это повышает шансы на 429?**
Да. Лимит считается по IP, а jobs одного workflow (verify, checks, e2e, drills) — отдельные раннеры, и каждый при
промахе кэша `setup-java` качает всё дерево зависимостей сам. Первый прогон новой ветки — пик: кэш пуст во всех
jobs сразу. Добавляются чужие сборки на том же пуле IP GitHub. Меньше запросов: `needs` (последовательно, но
дольше), один job «прогревает» кэш (`dependency:go-offline`) для остальных, общий кэш по хэшу POM.

**Q: Повторы на 429 включены, а job всё равно упал — почему, и при чём тут кэш?**
Повторы растянули ожидание на 5 минут (10 + 20 + 40 + 80 + 160 с), а Central всё это время отвечал 429: повторы
лечат короткий всплеск, не долгий лимит. Настоящая причина — холодный кэш: `setup-java` с `cache: maven` строит
один ключ из хэша *всех* `pom.xml` репозитория, так что все workflow делили один кэш, первый закончивший job
сохранял только свои зависимости, а промах не имел запасного варианта (`restore-keys`). Решение — свой composite
action `.github/actions/maven-cache`: ключ на подпроект, `restore-keys` (вчерашний кэш подпроекта, потом любой),
сохраняет только первый job (verify), остальные лишь восстанавливают; в кэше и дистрибутив Maven от `mvnw`.

**Q: Какие готовые решения против 429 есть в Java?**
- Maven сам (Resolver 1.9.16+): повторы на 429/503 — `aether.connector.http.retryHandler.count` (по умолчанию 3),
  `...interval` / `...intervalMax`, `...serviceUnavailable=429,503`; в Resolver 2 префикс `aether.transport.http.`.
  Ставится в `.mvn/maven.config` или `-D…` в CI. У нас Maven 3.10 = Resolver 2: повторы на 429 включены по
  умолчанию (3 × от 5 с), в `.mvn/maven.config` подняты до 5 × от 10 с.
- Repository manager как прокси Central: Sonatype Nexus, JFrog Artifactory, Reposilite.
- Повторы в коде (клиент): Spring Framework 7 `@Retryable` / `RetryTemplate` (backoff, jitter) и
  `@ConcurrencyLimit` (`@EnableResilientMethods`) — без зависимостей; Resilience4j (`Retry`, `RateLimiter`,
  `CircuitBreaker`, `Bulkhead`); Failsafe (`dev.failsafe`); Spring Retry (предшественник, теперь в ядре).
- Ограничение у себя (сервер или клиент): Bucket4j (token bucket, в т.ч. распределённый через Redis/Hazelcast),
  Guava `RateLimiter`, Resilience4j `RateLimiter`; на входе — Spring Cloud Gateway `RequestRateLimiter`, Envoy
  rate limit.
Правило клиента: повторять только идемпотентные запросы, exponential backoff + jitter, уважать `Retry-After`,
ограничить число попыток.

### Зависимости

**Q: Что делает Renovate?**
Бот, который следит за версиями всего, от чего зависит репозиторий, и предлагает обновления обычными PR: находит
зависимости в `pom.xml`, workflow (Actions, образы сервисных контейнеров), Dockerfile, Compose и — по комментариям
`# renovate:` (regex-manager) — в `platform/apps/values.yaml`; сравнивает с реестрами (Maven Central, Docker Hub,
GHCR, Helm, GitHub); открывает PR с новой версией и changelog, на котором идёт CI затронутых подпроектов; ведёт issue
Dependency Dashboard; делает rebase и заменяет устаревшие PR. У нас (`renovate.json`, ADR-0032): GitHub App от Mend
(план Community, режим Interactive — «Scan and Alert»), понедельник до 6 утра, ≤ 5 открытых PR, группы (Actions,
Maven-плагины, инструменты качества), без автомержа — обновление чарта платформы своего CI не имеет и проверяется
bootstrap'ом. Dependabot встроен в GitHub, но произвольные файлы (regex) не читает.

**Q: Renovate сам делает PR?**
Да, от имени `renovate[bot]`: создаёт в репозитории ветку (`renovate/<группа или зависимость>`), коммитит новую
версию и открывает PR с таблицей «было → стало», release notes и чекбоксами (например, rebase). Дальше сам делает
rebase при конфликтах и обновляет PR, если вышла версия новее; закрытый без merge PR этой версии больше не предлагает.
Не мерджит (`automerge: false`), в main не пушит, чужие ветки не трогает. Сначала — issue Dependency Dashboard; PR —
по расписанию (понедельник до 6 утра) или сразу, если отметить обновление в Dashboard.

### Учения (drills)

**Q: Что такое drill?**
Учения (как fire drill — пожарные учения): плановая, контролируемая проверка отказоустойчивости. В 15 —
`scripts/drills.sh`: намеренно ломаем часть системы (пауза Kafka, `kill -9` сервиса или Kafka Connect, остановка
Connect) и проверяем, как каждый режим доставки переживает отказ, и что после восстановления у каждого принятого
заказа ровно один наряд (reconciliation — сверка).

**Q: Чем учения отличаются от e2e?**
e2e (end-to-end) проверяет, что весь поток работает в нормальных условиях. Учения проверяют поведение при сбоях.
e2e — предусловие для учений.

### Платформа

**Q: Что такое «платформа»?**
Общий Kubernetes-кластер для всех подпроектов (`platform/`), разворачиваемый по GitOps (состояние кластера описано
в Git). `platform/bootstrap.sh <профиль> [ревизия]` создаёт кластер kind (Kubernetes in Docker), ставит Argo CD и
корневое Application (ресурс Argo CD: «разверни этот путь Git в этот namespace»). Дальше Argo CD по схеме
App-of-Apps (одно Application порождает остальные) разворачивает компоненты (Envoy Gateway, CloudNativePG, Strimzi,
KEDA, …) и приложения подпроектов. Профили `minimal`, `scaling`, `full` — наборы флагов в `platform/apps/values-*.yaml`.

**Q: Что такое kind и почему платформа на нём? Это какой-то Unix?**
kind — Kubernetes IN Docker: инструмент, а не ОС. Каждый узел кластера — Docker-контейнер из образа
`kindest/node` (Linux с containerd, kubelet и, на control-plane, API-сервером); поды запускаются внутри этих
контейнеров. На Windows: Windows → WSL2 (Linux VM) → Docker → узлы kind → containerd → поды. Почему kind: локально и
бесплатно, тот же кластер в CI (`helm/kind-action`), несколько узлов (control-plane + 2 воркера → affinity и метки
имеют смысл), одноразовый (`kind create/delete cluster`), локальные образы — `kind load docker-image`.
Альтернативы: minikube, k3d (k3s в Docker), Kubernetes в Docker Desktop; в облаке — EKS, AKS, GKE.

**Q: Почему `kubectl get app catalog` не находил готовый `App`, хотя тот был Ready?**
`app` — это и наш вид `App` (группа `platform.hephaestus.ibikus.de`), и короткое имя Argo CD `Application`. kubectl
разрешает имена по кэшу discovery (`~/.kube/cache`); сразу после установки XRD новый CRD в кэше ещё нет, и `app`
уходил к `applications.argoproj.io` — в `hephaestus-25` такого нет. В скриптах 25 только полные имена
(`apps.platform.hephaestus.ibikus.de`, [25-crossplane/scripts/lib.sh](../../25-crossplane/scripts/lib.sh)).

**Q: Чем в проекте сделаны e2e-тесты на кластере?**
Bash-скриптами без тестового фреймворка (`<подпроект>/scripts/e2e.sh` + `lib.sh`): шаги с проверками `ok`/`FAIL`,
`kubectl` (`apply`, `wait`, `get -o jsonpath`, `logs`), `curl` через Gateway с заголовком `Host`, `grep`/`awk`;
ожидание — по состоянию с дедлайном, не `sleep`. Что неудобно с ноутбука — вспомогательными подами (в 26: `fortio`
для нагрузки, `curlimages/curl` для события в брокер). Почему: один скрипт на ноутбуке и в CI на kind, без второго
языка, читается как инструкция. Цена: хрупкость под Git Bash (`kubectl run -i` без терминала), нет отчётов и
повторов. Альтернативы: Kyverno Chainsaw / KUTTL (декларативные YAML-тесты), Go e2e (`knative.dev/pkg/test`,
`sigs.k8s.io/e2e-framework`), Testcontainers с k3s, bats.

**Q: Можно ли писать e2e на Cucumber — сценарии на Gherkin, а шаги отключают и подключают компоненты?**
Да: Cucumber-JVM как отдельный Maven-модуль; шаги на Java говорят с кластером через API (fabric8 Kubernetes
Client — поды, ресурсы Knative/Chaos Mesh как generic-ресурсы, логи), HTTP через `HttpClient`/RestAssured, ожидания
через Awaitility; «отключить компонент» — шаг вроде «база kn-db лежит» (масштаб в 0, удаление пода, эксперимент 24).
`Scenario Outline` с таблицей подходит для «четырёх вариантов старта», теги `@ci`/`@laptop` делят наборы, отчёты из
коробки. Цена — модуль, glue-код и его сопровождение. Рядом: Karate (Gherkin-подобный DSL, HTTP без Java-кода).

**Q: Что такое Backstage?**
Фреймворк для внутреннего портала разработчика (IDP), открыт Spotify в 2020, проект CNCF. Четыре опоры: Software
Catalog (сущности `Component`, `API`, `System`, `Domain`, `Resource`, `Group`, `User` в YAML, граф связей и
владельцев), Software Templates (scaffolder: форма → код/конфиг → PR, golden path), TechDocs (Markdown из репо через
MkDocs в карточке компонента), плагины (Kubernetes, Argo CD, CI, мониторинг). Устройство: React-фронтенд + Node/TypeScript
бэкенд + PostgreSQL; это каркас, не продукт — своё приложение из `create-app`, свои плагины и образ (27). Критика:
нужна команда на сопровождение, каталог врёт без автоматических проверок, ценность — только если через портал идёт
работа. Альтернативы: Port, Cortex, OpsLevel (SaaS), Roadie (управляемый Backstage), Red Hat Developer Hub. В
Hephaestus — витрина платформы: каталог подпроектов, TechDocs из `docs/`, шаблон → `App` из 25 → PR → Argo CD → Crossplane.

### Разработка через тесты

**Q: Почему после первой сборки столько ошибок — не многовато ли?**
Так и задумано: это фаза RED. Сначала пишутся тесты на поведение, которого ещё нет (в 23 — 13 падений и 2 ошибки
компиляции на флагах Ordering), и падают они ровно там, где ожидалось: тест, который прошёл до кода, ничего не
доказывает. Затем код — и те же тесты зелёные (GREEN). Плохо было бы другое: падения не там (опечатка, чужой тест)
или ни одного падения.

### Терминал и Git Bash

**Q: Почему у скриптов расширение `.sh`?**
Традиция: `sh` — Bourne shell. Для запуска расширение не нужно: интерпретатор задаёт shebang (первая строка,
`#!/usr/bin/env bash` или `#!/bin/sh`), право на запуск — бит исполнения (`chmod +x`). `.sh` — для людей и
инструментов: подсветка, `shellcheck`, наша CI-проверка `*.sh|*.py`, ассоциация в Git Bash. У нас bash-скрипты
(`[[ ]]`, массивы, `pipefail`) работают на хосте и в CI; POSIX `sh` (`register-schemas.sh`,
`register-connector.sh`) — потому что выполняются и в контейнере `curlimages/curl`, где bash нет.

**Q: Из какого каталога запускать команды прогона?**
Из корня репозитория (каталог с `pom.xml`, `platform/` и подпроектами): пути в командах (`20-progressive-delivery/scripts/…`, `target/…`)
относительные от него. Сами скрипты переходят в свой подпроект (`cd "$(dirname "$0")/.."`), поэтому их можно звать
откуда угодно, а вот перенаправления `> target/…` пишутся относительно текущего каталога.

**Q: Зачем `kubectl` запросил у файрвола доступ в сеть?**
Это входящий порт, не выход наружу: `kubectl port-forward --address 0.0.0.0` слушает на всех сетевых интерфейсах,
и Windows спрашивает, пускать ли к нему соединения из сети. В 21 скрипт открывал так порт OpenBao, чтобы до него
дотянулись контейнеры cosign; на Docker Desktop это не нужно (`host.docker.internal` ведёт на loopback хоста), и
теперь там слушается только 127.0.0.1. Разрешённое правило для `kubectl.exe` стоит удалить в настройках брандмауэра.

**Q: Работает ли Claude на моём компьютере?**
Нет: модель работает в облаке, а к компьютеру подключается через приложение Claude — читает и пишет файлы в
подключённой папке и запускает в ней команды. Работа идёт только во время ответа; выключенный компьютер или
закрытое приложение — нет доступа к файлам. Docker, kind и kubectl под учёткой пользователя запускает человек.

**Q: Почему после команды «ничего не происходит»?**
Вывод долгой команды (`gh run watch`) направлен в файл (`> file 2>&1`). Смотреть параллельно: `tail -f file`.

**Q: Долгий скрипт молчит — можно ли прервать его Ctrl+C и запустить снова?**
Молчит он из-за `| tail -30` или `> file`: вывод появится в конце или лежит в файле (`tail -f file`). Ctrl+C
прерывает скрипт; наши e2e-скрипты начинают с `docker compose down -v`, поэтому повторный запуск безопасен. Прерывать
стоит, только если команда не та — иначе потеряно время сборки.

**Q: Скрипт эксперимента «уже полчаса не заканчивается» — что случилось?**
Ресурс Chaos Mesh удаляется только после того, как контроллер восстановит поды (финализатор). Если эксперимент не
внедрился (в 24 — разошедшиеся сертификаты контроллера и daemon), восстановление тоже не завершится, и
`kubectl delete` ждёт вечно. Скрипты 24 ждут 60 с, потом снимают финализатор аннотацией
`chaos-mesh.chaos-mesh.org/cleanFinalizer=forced`; при этом под может остаться «грязным» (правила iptables), поэтому
следующий эксперимент начинается со свежих подов.

### Домен Hephaestus

**Q: Что такое Ordering?**
Сервис приёма заказов мастерской (Maven-модуль `ordering`, образ `hephaestus/cdc-debezium-ordering`, пришёл из 13/14).
`POST /api/orders`; stock order (например `HAMMER-01`) — резерв со своего склада (модуль `inventory`), сразу READY;
custom order (например `IRON-01`) — цена у Forge по gRPC (`QuoteService`), затем `WorkOrderRequest` (Avro) уходит
Forge: в режиме `debezium` через таблицу `ordering.outbox` и Debezium, в `modulith` — relay Spring Modulith.
`ForgeEvent` из `cdc.forge.events` переводит заказ в READY или REJECTED. Spring Boot 4 + Spring Modulith (модули
`ordering`, `inventory`), своя PostgreSQL, схемы — Flyway. Соседи: forge-service (цена и наряды), supplier-stub
(заглушка поставщика материалов).

## Ожидаемые

### Java и Spring
- Что такое Spring Modulith и чем «модуль» отличается от Maven-модуля?
- Как `@ApplicationModuleListener` и event publication registry (журнал публикаций событий) обеспечивают доставку?
- Почему `OutboxWriter` — синхронный `@EventListener`, а не `@TransactionalEventListener`?
- Как Flyway выбирает схему для `flyway_schema_history`, и при чём здесь `search_path` и `"$user"`?
- Зачем Testcontainers, и чем `@ServiceConnection` удобнее ручных свойств?
- Где в Hephaestus есть Swagger UI? (Только в каталоге 02 — показывает рукописный `catalog-api.yaml`; копия каталога в 18 без UI; в Backstage 27 API каталога пока не заведён.)

### Kafka, Avro, контракты
- Чем producer-driven контракт (Spring Cloud Contract) отличается от consumer-driven (Pact), и когда какой выбрать?
- Как из одного YAML-контракта SCC получаются тест провайдера и stub для потребителя, и почему контракт годится как документация API?
- Почему инкрементальная генерация SCC может молча выключить контрактные тесты и устаревшие stubs в сборке без `clean`?
- Почему stub из XML-контракта может подойти к «чужому» запросу (XPath по каждому элементу), и зачем `priority`?
- Чем Avro + Schema Registry (Apicurio) лучше JSON в Kafka? Что такое совместимость BACKWARD?
- Как устроены байты сообщения Apicurio (schema id в payload vs headers)?
- Что такое idempotent producer, `max.block.ms`, `delivery.timeout.ms`, и почему timeout в `get()` не отменяет отправку?
- At-least-once vs exactly-once: где дубликаты, и как потребитель становится идемпотентным?
- Что проверяет Pact и чем consumer-driven contract отличается от schema registry?

### CDC и Debezium
- Что такое outbox pattern и проблема dual write?
- Как работает logical replication в PostgreSQL: publication, replication slot, `wal_level=logical`, pgoutput?
- Почему слот держит WAL, и что делает `max_slot_wal_keep_size`?
- Что такое Kafka Connect: worker, connector, task, converter, SMT (Single Message Transform)?
- Зачем Outbox Event Router, и почему heartbeat пришлось фильтровать?
- Почему после паузы Kafka коннектор ждал 5 минут (`scheduled.rebalance.max.delay.ms`, incremental cooperative rebalancing)?
- Почему задержка CDC (~0,5 с) выше, чем у relay (~15 мс)?

### Event sourcing и CQRS
- Чем event sourcing (состояние = журнал событий) отличается от event-driven architecture (события = сообщения)?
- Что такое stream (поток событий одного aggregate) и как из него получается состояние (`fold`, decide/evolve)?
- Как работает optimistic concurrency в журнале (`expectedVersion`, `unique(stream_id, version)`), и почему ответ — 409?
- Почему `bigserial` не годится как глобальный порядок для чтения, и что делает `pg_snapshot_xmin` (ADR-0018)?
- Что такое projection (проекция) и read model, что хранит checkpoint, и почему batch и checkpoint — одна транзакция?
- Как перестроить (rebuild/replay) read model, и почему publisher перестраивать нельзя?
- Что такое upcasting (подъём старой версии события при чтении), и чем он лучше миграции данных журнала?
- Что такое snapshot агрегата, и когда он нужен?
- Как ответить на вопрос «сколько было на складе в прошлый вторник» (time travel)?
- CQRS: почему запись не читает проекции, и что такое eventual consistency для пользователя?
- Как журнал служит outbox (ADR-0019), и зачем стабильный `eventId`?
- GDPR против неизменяемого журнала: crypto-shredding, ссылки на персональные данные.
- Когда event sourcing не нужен? Чем свой event store отличается от EventStoreDB (Kurrent) и Axon?

### Temporal и workflow-оркестрация
- Что такое durable execution, и как Temporal восстанавливает workflow после падения (история событий, replay)?
- Workflow и activity: что где выполняется, почему activity at-least-once, и как участнику быть идемпотентным?
- Почему код workflow должен быть детерминированным, и что запрещено (время, `Random`, I/O, конфигурация)?
- Что такое task queue, sticky queue и long poll; что происходит, когда воркер участника лежит?
- `startToClose` против `scheduleToClose`; почему таймаут между неудачными попытками приходит с `RetryState.TIMEOUT`?
- Как сделать компенсации саги в Temporal: стек компенсаций, `CancellationScope`, detached scope, `io.temporal.workflow.Saga`?
- Signal, query, update — чем отличаются, что пишется в историю, что работает у закрытого workflow?
- Durable-таймеры: как workflow ждёт 14 дней, и как это протестировать за миллисекунды (`TestWorkflowEnvironment`)?
- Как изменить код, пока идут workflow старой версии: `getVersion`, replay-тест, worker versioning (Build IDs)?
- Почему изменение без `getVersion` может не упасть сразу, а молча изменить идущие workflow (учение 6)?
- Workflow id и `WorkflowIdReusePolicy` / conflict policy: как сделать старт идемпотентным?
- Что такое local activity, continue-as-new, child workflow, Schedule — и когда что нужно?
- Где узкие места Temporal по производительности (история, шарды, persistence), и что показало учение 5?
- Temporal против Camunda 8 (код против BPMN, лицензия) и против своей таблицы саги из 10?
- Как развернуть Temporal в Kubernetes: Helm-чарт без встроенных БД, schema job как хук, `numHistoryShards`?

### Быстрый старт и производительность JVM
- Из чего складывается старт Spring Boot-сервиса, и что из этого убирают AOT cache, Spring AOT и native image?
- Что такое AOT cache (Project Leyden, JEP 483/514/515), чем он отличается от CDS, и как его создать и проверить (`-XX:AOTMode=on`)?
- Почему кэш привязан к JDK, classpath и GC, и почему в JDK 25 он не работает с ZGC (JEP 516 в 26)?
- Что такое Spring AOT processing, что он «замораживает» на сборке, и когда он ломает приложение?
- GraalVM native image: closed world, анализ достижимости, build-time initialization, reachability metadata, `RuntimeHints` — что и когда надо подсказывать?
- Почему native стартует за сотни мс и живёт в 128 МиБ, но после прогрева может быть медленнее JVM (JIT, PGO, Serial GC в CE)?
- Как выбрать GC: G1 против ZGC (generational) против Serial; что такое «server-class machine» и почему в маленьком контейнере JVM выбирает Serial?
- Как профилировать в контейнере: JFR (запись, настройки profile, `jfr print`), JDK Mission Control?
- Зачем быстрый старт в Kubernetes: startup/readiness probes, HPA/KEDA, scale-to-zero, холодный под и p99?
- CRaC, Buildpacks, Oracle GraalVM PGO — что это и когда лучше AOT cache?
- Почему в Docker нехватка памяти может не проявляться (swap по умолчанию = ещё один лимит), и как мерить честно (`--memory-swap`)?
- Почему `docker stats` показывает больше памяти, чем NMT, и как запись JFR своим страничным кэшем доводит контейнер до OOM?
- Сколько памяти нужно ZGC по сравнению с G1, и почему короткие паузы GC не обязательно улучшают p99 запросов?
- Чем «Started in» Spring отличается от времени до готовности, и какое из них важно автоскейлеру?

### Service mesh
- Что такое service mesh и что он берёт на себя вместо приложения (mTLS, идентичность, доступ, ретраи, таймауты, веса), а что нет?
- Istio Ambient против sidecar: ztunnel и waypoint, HBONE, чем платим в каждом режиме (память, рестарты, Job)?
- Что такое SPIFFE-идентичность в Istio и как она связана с ServiceAccount?
- STRICT против PERMISSIVE: что ломается на краю mesh (вход, операторы БД) и как это решить?
- Почему L4-политика ztunnel за waypoint видит идентичность waypoint, а не клиента, и как тогда делить политику на L4 и L7?
- Gateway API в mesh (GAMMA): HTTPRoute с parentRef на Service; где кончается стандарт и нужен API Istio (DestinationRule, AuthorizationPolicy)?
- Почему нельзя смешивать VirtualService и HTTPRoute для одного сервиса в ambient?
- Ретраи в mesh и в коде: идемпотентность, шторм ретраев, почему таймаут клиента должен быть больше таймаута маршрута?
- Outlier detection против circuit breaker: кто видит поды, кто знает смысл операции?
- Почему ретраи HTTPRoute в Istio не повторяют таймаут попытки, и что с этим делать?
- Канареечный релиз весами маршрута: как проверить распределение и откатиться?
- Linkerd, Cilium service mesh, Kiali — чем отличаются и когда что?

### Прогрессивная доставка и SLO
- Где в Hephaestus метрики, Actuator, Prometheus и Grafana? (Actuator и Micrometer — в каждом сервисе; 11 — OpenTelemetry в стек LGTM: Prometheus, Grafana, Loki, Tempo; 20 — kube-prometheus-stack: Prometheus Operator, PodMonitor, правила SLO, Alertmanager; в книге — главы 7.1 и 7.2.)
- Что такое canary, blue-green, rolling update, и когда что? Чем вес трафика отличается от числа подов canary?
- Как Argo Rollouts двигает трафик (плагин Gateway API, `trafficRouting`), и что делает `AnalysisTemplate`?
- Почему анализ canary должен проваливаться на «нет данных», и как это выразить в PromQL (`or vector(0)`, NaN)?
- Как Argo CD уживается с контроллером, который меняет поле ресурса (`ignoreDifferences`, `RespectIgnoreDifferences`)?
- Чем Argo Rollouts отличается от Flagger, а пороговый анализ — от Kayenta?
- SLI, SLO, SLA, error budget — что это и кто их выбирает?
- Что такое burn rate, и зачем multi-window multi-burn-rate алерты (14,4 / 6 / 3 / 1)?
- Как Alertmanager группирует и маршрутизирует алерты (route, receiver, groupWait, `AlertmanagerConfig`)?
- Зачем генерировать правила SLO (Sloth, Pyrra, OpenSLO), а не писать PromQL руками?
- Skaffold или Tilt для внутреннего цикла, и почему профилю dev не нужны шаги canary?

### Безопасность поставок и секреты
- Что такое SBOM, чем CycloneDX отличается от SPDX, и что из SBOM можно проверить при допуске?
- Как Trivy находит уязвимости в образе, и что значит `--ignore-unfixed`?
- Подпись образа cosign: ключ, KMS (`hashivault://`), keyless (Fulcio, OIDC) — чем отличаются и где ключ?
- Что такое журнал прозрачности Rekor, и почему проверка «offline» всё равно опирается на него?
- Что такое аттестация (in-toto, DSSE), и чем она отличается от подписи?
- Почему образ закрепляют по digest, и как Kyverno превращает тег в digest (`mutateDigest`)?
- Kyverno, Gatekeeper, ValidatingAdmissionPolicy, policy-controller — что выбрать для проверки подписей?
- Чем Enforce отличается от Audit, и почему `failurePolicy: Fail` только для своего namespace?
- OpenBao и Vault: seal/unseal, Shamir, auto-unseal, KV v2, Transit, Kubernetes auth.
- Static seal OpenBao: чем ключ из Secret отличается от Shamir и от KMS, и почему потеря ключа = потеря хранилища?
- Self-initialization OpenBao: почему выполняется только на пустом хранилище, что с root token, как менять роли потом?
- Генераторы External Secrets и PushSecret: как родить секрет в кластере, не записав его в Git, и не перезаписать ротированный?
- Почему скрипты входят в OpenBao токеном ServiceAccount (Kubernetes auth), а не root token, и что дают короткие токены и их отзыв?
- External Secrets против Sealed Secrets и SOPS: где ключ, как ротировать, что в Git?
- Как ротировать секрет без простоя (порядок: хранилище → потребитель → клиенты, кэш токенов, два секрета)?
- cert-manager: Issuer, ClusterIssuer, CA, ACME, `renewBefore`, `rotationPolicy`; как Envoy подхватывает новый сертификат?

### Качество кода и зависимостей
- Error Prone: чем отличается от линтера (SpotBugs, Checkstyle), как он встраивается в javac, и почему на JDK 25 ему нужны `--add-exports`?
- NullAway и JSpecify: `@NullMarked`, `@Nullable`, «аннотированный код»; чем это отличается от `Optional` и от проверок в рантайме?
- Почему NullAway обычно не включают для тестов, и как исключить сгенерированный код (OpenAPI, MapStruct)?
- Мутационное тестирование: мутант, «убит», «выжил», NO_COVERAGE, сила тестов; почему 92 % покрытия строк ещё ничего не значат?
- Как выбрать порог PIT, и почему PIT обычно гоняют без интеграционных тестов?
- Quality gate SonarQube: условия на новый и на весь код, рейтинги A–E, режимы MQR и Standard Experience; почему gate надо опрашивать, а не только отправить анализ?
- SonarQube Community против Developer/SonarCloud: чего нет (ветки, PR-декорация) и что это меняет в условиях gate?
- Как хранить токен анализа, чтобы он не попал в лог CI?
- Renovate против Dependabot; что такое regex-manager, группировка, расписание, Dependency Dashboard; почему без автомержа?
- Maven: как сливаются списки конфигурации плагина (`combine.children`, `combine.self`), и что делает профиль с тем же id в дочернем POM?
- Почему инкрементальная компиляция прячет находки статического анализа?

### Feature flags
- Какие бывают флаги (release toggle, ops kill switch, permission, experiment), и почему у каждого свой срок жизни и владелец?
- Release toggle против canary из 20: что включается — код или версия; кого затрагивает — долю клиентов или долю запросов?
- Почему поэтапное включение должно быть «липким» по клиенту (`fractional` по `targetingKey`), и почему 100 клиентов на 10 % дают не 10 %, а 5?
- Провайдер flagd in-process против RPC: задержка, поведение при недоступном flagd, сколько вычислений флагов на один запрос (в 23 — 4 × 500 мс = 2 с)?
- Безопасные значения по умолчанию: что сервис делает, когда флагов нет совсем, и почему kill switch по умолчанию «открыт»?
- GitOps против ops-флагов: почему Argo CD должен игнорировать `data` ConfigMap флагов (`ignoreDifferences` + `RespectIgnoreDifferences`), и чем платим?
- Почему правка смонтированного ConfigMap доходит до пода за 1–2 минуты, а не за секунды, и как ускорить (sync flagd по HTTP/gRPC, флаг-сервис)?
- Флаговый долг: как не дать флагам жить вечно (владелец, вид, дата пересмотра, проверка в CI), и как удалить флаг?
- OpenFeature как стандарт против SDK вендоров (LaunchDarkly, Unleash, ConfigCat): что остаётся при смене провайдера?
- Семантические соглашения OpenTelemetry для флагов (`feature_flag.key`, `feature_flag.result.variant`) и наша метрика `feature_flag.evaluations`.
- Почему Service с именем `flagd` уронил flagd (`FLAGD_PORT=tcp://…` от service links), и зачем `enableServiceLinks: false`?
- Почему `docker compose start flagd` запускает заново и его зависимость `flags-init`, и чем это опасно для состояния в томе?

### Chaos engineering
- Что такое steady state, гипотеза, blast radius и условия прерывания эксперимента; чем эксперимент отличается от теста?
- Game day против хаоса в CI против хаоса в проде: что проверяет каждый и чем рискует?
- Как Chaos Mesh вносит сбои: `tc netem`, iptables и прокси (HTTPChaos), stress-ng в cgroup, `/etc/resolv.conf` (DNSChaos), vDSO через ptrace (TimeChaos)? Почему chaos-daemon привилегирован?
- Почему задержка netem 1,5 с на пакетах срабатывает как connect timeout, а не read timeout, и почему один запрос через задержку 1 с на пакет длится 3 с?
- Почему TimeChaos не меняет `System.nanoTime`, и что сломалось бы при прыжке часов во время открытого circuit breaker'а?
- Почему DNSChaos не работает с `readOnlyRootFilesystem`, и как поступить: ослабить защиту или отказаться от эксперимента?
- Почему DNS-сбой не виден сразу (keep-alive соединения, кэш резолва JVM `networkaddress.cache.ttl`)?
- Почему результат эксперимента зависит от предыдущего (окно circuit breaker'а), и как это учитывать в game day?
- Составные сбои: почему открытый breaker и потерянный кэш вместе дают 503, хотя каждый по отдельности переживается? Как защититься (второй уровень кэша, ограничение fallback)?
- Почему клиент Redis теряет записи после рестарта сервера, и чем опасно «глотать» ошибки кэша?
- Chaos Mesh против LitmusChaos против Toxiproxy против сбоев в коде; что даёт Workflow со StatusCheck, и почему его «Accomplished» не значит «успешно»?
- Helm-чарт, генерирующий сертификаты при рендере, под Argo CD: почему расходятся CA, и что делать (cert-manager, ignoreDifferences)?

### Crossplane
- Что такое «платформа как API», и чем XRD (CompositeResourceDefinition) + Composition отличаются от CRD + оператора?
- Crossplane v2: почему XR стал namespaced и куда делись claims? Какие ресурсы может собирать Crossplane, кроме managed resources облачных провайдеров?
- Как работает композиция-конвейер (`mode: Pipeline`): что функция получает (observed) и что возвращает (desired), и почему её вызывают снова и снова?
- Как задать порядок «база → миграция → приложение» без волн Argo CD — условием по наблюдаемому состоянию? Почему в имени Job хэш образа?
- go-templating против patch-and-transform против KCL/Python: что выразимо в каждом (условия создания ресурса, статус из наблюдаемого)?
- Как проверить композицию без кластера (`crossplane composition render`, фикстуры observed/expected), и почему это обязательно для текстовых шаблонов?
- Валидация на уровне API: OpenAPI enum и CEL-правило (`x-kubernetes-validations`) в XRD; что проверяет `kubectl apply --dry-run=server`?
- Почему композиция молча не создаёт ресурс без прав (aggregate ClusterRole `rbac.crossplane.io/aggregate-to-crossplane`)?
- Дрейф: как Crossplane возвращает удалённый Deployment и откатывает ручную правку, и чем это отличается от selfHeal Argo CD?
- Удаление XR: как удаляются вложенные XR и их ресурсы (база тоже), и как защитить данные от случайного удаления?
- Crossplane против Helm против Kustomize против своего оператора против Terraform/OpenTofu: где проходит граница?
- Crossplane Operations (`Operation`, `CronOperation`, `WatchOperation`): какие задачи эксплуатации они решают?

### Knative
- Что делает Knative Serving сверх Deployment + HPA: ревизии, Route, scale-to-zero, activator, queue-proxy, KPA?
- Как запрос попадает в сервис с нулём подов: activator держит запрос, autoscaler поднимает под — и сколько это стоит (пол ~1,1 с в 26)?
- Почему холодный старт Spring JVM 5,4 с, AOT 3,6, Spring AOT 3,1, native 1,3 с, а Java без фреймворка 1,1 с? Что из этого — Knative, а что — приложение?
- Concurrency против RPS: почему автоскейлер Knative смотрит на запросы в полёте, и почему 40 циклов curl не подняли второй под, а 50 соединений fortio — семь?
- `target` против `container-concurrency`, `min-scale`/`initial-scale`, окна stable/panic, scale-to-zero-grace-period: что подкрутить против холодного старта?
- Ревизии и раздел трафика: проценты, тег-маршруты, `latestRevision`; чем это отличается от canary Argo Rollouts с анализом метрик (20)?
- Ревизии под GitOps: почему раздел на именованную ревизию требует её существования, и как жить с selfHeal?
- Ingress Knative: Kourier, Istio, Contour, net-gateway-api; что такое KIngress и зачем Knative сам проверяет Gateway?
- Knative Eventing: Source, Broker, Trigger, Channel, Subscription; push против pull потребителя Kafka; почему InMemoryChannel только для учёбы?
- Почему непустой 2xx-ответ подписчика брокер считает ответным событием (и превращает текст в 502)?
- CloudEvents: атрибуты, binary и structured mode, расширения; почему PingSource нельзя задать свой тип события?
- Почему в native-образе Spring нет `EnvironmentInfoContributor`, хотя свойство включено переменной окружения (AOT и `@Conditional` при сборке)?
- Почему Knative превращает тег образа в digest, и что делать с образом, загруженным в kind (`dev.local`)?
- Knative против KEDA против серверлесс облака (Cloud Run построен на Knative API, AWS Lambda): что переносимо?

### Backstage
- Нужен ли учебному стенду HTTPS? (Решение: нет; обходы CSP `upgrade-insecure-requests` и `crypto.randomUUID` в 27 — осознанные, HTTPS разобран в 21.)
- Что такое внутренний портал разработчика (IDP), и чем портал отличается от платформы? Почему Backstage — каркас, а не продукт?
- Сущности каталога: `Component`, `API`, `System`, `Domain`, `Resource`, `Group`, `User`, `Location`, `Template`; как они связаны и кто владелец?
- Откуда каталог берёт сущности: файлы, URL-локации с маской, GitHub discovery, `catalog-info.yaml` в репо; как часто перечитывает и почему сразу после старта пусто?
- Как не дать каталогу врать (проверка «каждый подпроект ↔ Component» в CI)?
- Software Templates: параметры с JSON Schema, шаги (`fetch:template`, `publish:github:pull-request`), вывод; dry-run в CI. Почему golden path — это «всё, что положено» (App, запись каталога, impact-файл), а не один ресурс?
- PR из портала против `kubectl apply` из портала: почему GitOps; кто автор PR (токен портала, GitHub App, токен пользователя)?
- TechDocs: Docs as Code, mkdocs, builder local против external (CI собирает, портал читает из хранилища); почему `dir:` считается от `source-location` и не может выйти выше файла сущности?
- Плагин Kubernetes: как карточка находит поды (`kubernetes-id`, `kubernetes-label-selector`), какие права нужны (read-only ClusterRole)?
- Своё приложение Backstage: `create-app`, новая фронтенд-система, backend-модули; почему Node-сборку держать в контейнере?
- Конфиг Backstage: слои `app-config*.yaml` и `APP_CONFIG_*`, как сливаются объекты и массивы?
- Безопасный контекст браузера: почему портал на `http` ломается (`upgrade-insecure-requests`, `crypto.randomUUID`), и почему правильный ответ — HTTPS?
- Backstage против Red Hat Developer Hub, Port, Cortex, OpsLevel, Roadie: что выбирают и почему?

### BDD и Cucumber
- Что такое BDD, и чем сценарий на Gherkin отличается от теста? Given/When/Then, Background, Scenario Outline, теги.
- Cucumber-JVM: glue, step definitions, Cucumber expressions (`{int}`, `{string}`, `{word}`), hooks (`@Before`,
  `@After`, `@BeforeAll`), DI через picocontainer, контекст сценария.
- Как запускать Cucumber на JUnit Platform (Suite, `cucumber.features`, `failIfNoTests`), dry run, отчёты?
- Какие шаги писать: техника против предметной области; почему сценарий «пересказ curl» — анти-паттерн?
- Как сделать сценарии независимыми: откат, зарегистрированный до поломки, и очистка после упавшего сценария.
- Как не ослабить проверку при переводе с bash (таблица соответствия)?
- bash `e2e.sh` против BDD: читаемость, диагностика падения, стоимость, когда что выбрать?
- Cucumber против Karate, Spock, JBehave, Serenity; Gherkin против «просто JUnit + REST Assured».
- Почему окружение поднимают скрипты, а не шаги; как BDD живёт с Docker Compose и kind?
- Сколько BDD нужно проекту: кто пишет сценарии (разработчик, аналитик, тестировщик) и кто их читает?

### Kubernetes и платформа
- Что такое operator и CRD (Custom Resource Definition) на примере Strimzi и CloudNativePG?
- Чем API Strimzi v1 отличается от v1beta2 для `KafkaConnect`?
- Что такое Gateway API (GatewayClass, Gateway, HTTPRoute) и чем он отличается от Ingress?
- Как Argo CD sync waves и hooks задают порядок развёртывания?
- Почему образы закрепляют на `sha-<7>`, а не на `latest`?
- Как Kustomize собирает манифесты (base/overlays, images, configMapGenerator, patches)?

### GitHub Actions и CI/CD
- Что такое draft pull request, чем он отличается от обычного, и почему у нас каждый PR сначала draft (CI идёт, merge закрыт до «Ready for review»)?
- Нужен ли после зелёного draft отдельный «нормальный» PR? (Нет: тот же PR переводится в ready — `gh pr ready` / «Ready for review»; история, CI и обсуждение остаются.)
- PR смержен раньше, чем прошёл CI: что делают? (Смотрят прогон на `main` после merge; красный — fix-forward новым PR, а если `main` сломан надолго — `git revert` merge-коммита тоже через PR. Защита на будущее — branch protection с обязательной проверкой и `gh pr merge --auto`.)
- Где смотреть прогресс CI на `main`, и почему прогон стоит в «Waiting … for #60 to complete» (concurrency-группа: один прогон workflow на ветку за раз)?
- Идёт ли CI, если закрыть терминал и выключить компьютер? (CI — да, он на раннерах GitHub; `gh pr checks --watch && gh pr merge` — нет, это локальный процесс. `gh pr merge --auto` ждёт сам только при branch protection с обязательными проверками, без неё мержит сразу.)
- Почему фильтр `paths` в `pull_request` смотрит на все файлы PR, а не на последний коммит, и почему с ним нельзя просто сделать проверку обязательной?
- Что такое reusable workflow (`workflow_call`) и как передаются inputs и permissions?
- Почему публикация образов запускается только на main, и как проверить её до merge?
- Как Jib собирает образ без Dockerfile, и почему ему нужны зависимости в `~/.m2`?
- Почему на Windows теряется бит исполнения скриптов (`core.fileMode`), и как это поймать в CI?
- Что делать с `HTTP 429` от Maven Central (кэш, повтор, зеркало)?
- Как настроить rate limiting на Envoy Gateway (BackendTrafficPolicy, local vs global)?

### Maven
- Что такое reactor, `-pl`, `-am`, `-N`, `relativePath`, и почему артефакт из `~/.m2` требует установленного parent POM?
- Зачем enforcer `dependencyConvergence`?

### Учебник
- Почему книга на AsciiDoc и Antora, а не на Markdown (MkDocs, Zensical, Docusaurus)?
- Что такое playbook Antora, компонент и версия, и почему язык книги — это версия компонента?
- Как код из репозитория попадает в главу (Antora Collector, `include::…[tag=…]`), и почему удалённая метка ломает сборку книги?
- Зачем `runtime.log.failure_level: warn`?
- Почему в `.proto` нельзя поставить метку для книги (Pact-плагин хеширует файл)?
- Как книга собирается и раздаётся (образ с Antora и Ruby, compose, nginx на 8090), и почему ничего не ставится на Windows?
- Почему `asciidoctor-kroki` 1.x ломает Antora 3 (Asciidoctor.js 2 против 4), и почему версии расширений надо закреплять?
- Почему Assembler (PDF) молча ничего не делает с Antora 3.1, и как это нашли?
- Как получить PDF на каждую главу и на всю книгу (`root_level`, `:assembly-docname:`), и откуда берутся кнопки PDF на статическом сайте?
- Почему подписи Mermaid видны на сайте, но пропадают в PDF (`foreignObject`, `htmlLabels: false`)?
- Почему в PDF кириллица на диаграмме — квадратики, а латиница видна (шрифт `trebuchet ms` → Helvetica без кириллицы), и как это лечится?
- Как раскрашивать диаграммы по смыслу (`classDef`), и какие цвета приняты в книге?
- Почему книга построена по жизненному циклу ITIL (Version 5), и чем он отличается от цепочки ценности ITIL 4?
- Все ли части книги сохраняются в GitHub: исходники, собранный сайт, PDF?
- Почему закрылся Git Bash при вставке блока с `set -e`, и почему `docker compose run` «съедает» следующие строки вставки (stdin, `-T`)?
- Почему сборка PDF падала каждый раз с другой внутренней ошибкой Ruby (frozen String/Hash, singleton class, SyntaxError) и как отличить ошибку в контенте от нестабильной среды (тот же вход несколько раз)?
- Как устроена сквозная нумерация 1.1.1.1 и почему номера пишутся в исходнике, а сборка их только проверяет?
- Какие темы жизненного цикла пока не освоены в Hephaestus (Log4brains, Structurizr, Event Storming, NFR, модель угроз, релизы, OpenTofu, DR, инциденты, DORA)?
- Как рисуются диаграммы в книге? (Текстом в исходнике главы — Mermaid, PlantUML, D2 и др. — и рендерятся Kroki при сборке; диаграмма меняется вместе с текстом в одном коммите.)
- Какие паттерны использованы в Hephaestus и где? (Глава 2.8: перечень по группам, затем определения и места в подпроектах.)
- Как нумеруются вложенные статьи? (Продолжают разделы главы: под 4.2 с разделами 4.2.1–4.2.10 первая статья — 4.2.11.)
- Где посмотреть готовую главу? (Артефакт `textbook` последнего прогона CI книги на `main` — сайт и PDF; локально `scripts/build.sh --all` и сайт на http://localhost:8090; исходник — `docs/textbook/ru/modules/ROOT/pages/`.)

### Cloud Native и двенадцать факторов
- Есть ли у нас правила двенадцатифакторного облачного приложения, и выполняются ли они? (Живой аудит `docs/twelve-factor-audit.md`, ADR-0039, проверка `22-quality-gates/scripts/test/twelve-factor-check.sh` в CI, глава 2.9.)
- Что такое Cloud Native по определению CNCF, и какие подпроекты Hephaestus закрывают его технологии?
- Почему сессия шлюза-BFF в памяти пода нарушает фактор VI, и почему вторая реплика в Kubernetes ждёт нового тега образа?
- Почему фаза мягкой остановки (20 s) должна быть меньше `terminationGracePeriodSeconds`?

### Бэкап и восстановление
- Почему хранилище бэкапов стоит вне кластера, и как поды kind обращаются к контейнеру Docker по имени? (Глава 6.4.6, подпроект 29.)
- Как вернуть базу на момент перед ошибочным `DELETE`, и почему для этого в архиве должен быть и сам `DELETE`? (6.4.6–6.4.7.)
- Почему новая база не может писать в архив прежней (`Expected empty archive`)? (6.4.6.)
- Почему на время учения выключают автосинхронизацию Argo CD, и почему аннотации `skip-reconcile` недостаточно? (6.4.7.)
- За сколько Hephaestus возвращается после потери всего кластера, и куда уходит это время? (6.4.7: 426 с, из них 350 с — платформа.)

### Архитектура и паттерны
- С чего начать читать архитектуру Hephaestus? (`docs/arc42/README.md`, глава 2.1.3.)
- Почему модель одна на весь репозиторий, хотя подпроекты независимы, и что проверяет её скрипт? (2.1.2, ADR-0045.)
- Почему журнал решений остался реестром на GitHub, а не сайтом Log4brains? (2.2.2, ADR-0045.)
- Какие классические паттерны современная Java заменила языком, а какие остались? (2.8; примеры — 01, модуль `patterns`.)
- Чем отличаются MVP, модель представления и MVVM? Кто в каждом обновляет представление? (2.8; 01, `presentation`.)
- Чем реактор отличается от проактора и что будет, если его обработчик заблокируется? (2.8; 01, `reactor`.)
- Почему актору не нужны блокировки? Чего не хватает самодельному актору по сравнению с Pekko? (2.8; 01, `actor`.)
- Чем агрегатор сложнее разделителя? (2.8; 01, `splitter`.)
- Почему локатор служб хуже внедрения через конструктор? (2.8; 01, `servicelocator`.)

### Какое хранилище выбрать
- Чем документ в `jsonb` отличается от документа в MongoDB, и кто проверяет его форму? (Глава 2.6.8.2, подпроект 30.)
- Почему корзину меняют скриптом Lua внутри Valkey? (2.6.8.3.)
- Почему поиск в PostgreSQL выигрывает на 5 000 изделий и проигрывает на 100 000? (2.6.8.4.)
- Почему наполнение OpenSearch — проекция через CDC, а не сага? (2.6.8.5.)
- Почему запрос PostgreSQL может замедлиться с шестого выполнения? (2.6.8.7.)

### ИИ в сервисе (31)
- Зачем нужен RAG, и почему ищут и по векторам, и по словам? (4.11.2.)
- Кто на самом деле вызывает инструмент — модель или сервис? Что даёт MCP? (4.11.3.)
- Почему правило в промпте не защищает от подмены инструкций? (4.11.5.)
- Почему проверка выбрасывала верные ответы модели, и почему тесты этого не нашли? (4.11.8.)
- Что доказывает зелёный CI на заглушке, а что — оценка на настоящей модели? (4.11.7.)
- Почему после исправлений второй замер слабее первого как доказательство? (4.11.8.)

### Угрозы и лицензии
- Что должно делать полное хранилище сессий: отказывать новым или вытеснять старых? Кого заденет `noeviction`? (4.6, 07.)
- Почему одного Content-Length мало, чтобы ограничить тело запроса? (4.6, 02.)
- Почему у блокировки за неверный пароль должен быть конец? (4.6, 07.)
- Чем принятая угроза отличается от открытой? (2.7, `docs/security/threat-model.md`.)
- Почему защита без теста в списке ASVS считается невыполненной? (2.7.)
- Чем LGPL отличается от EPL для библиотеки в JAR, и что значит `OR` и `AND` в выражении SPDX? (3.3, ADR-0048.)
- Какие десять рисков Cloud Native называет OWASP, и почему этот список нельзя считать стандартом? (2.10.)
- Почему подпись образа не спасает от взломанного действия GitHub, подключённого по тегу? (2.10.5.)
- Что увидит OpenTelemetry при атаке через `kubectl exec`, а что — только журнал аудита? (2.10.11.)
- Из каких частей состоит Argo CD, и что перестанет работать, если упадёт каждая из них? (5.6.2.)
- Почему приложение бывает `Synced` и одновременно `Degraded`, и где тогда исправлять ошибку? (5.6.5.)

### Продукт, инциденты и улучшение
- Почему срок нельзя предсказать по числу задач в плане, и чем чистые часы отличаются от срока? (1.4.2.)
- Почему `triage.sh` проверяет базу раньше подов, а релиз подозревает последним? (8.1.5.)
- При каком пороге пишут разбор и где живут открытые действия? (8.2.)
- Почему «за мержем пришёл fix» не заменяет долю неудачных изменений? (9.1.)
- Какие три вида процентов бывают у технического долга? (9.2.)
- Почему черновик ретроспективы от агента не содержит мнений? (9.3.)

### Docker и окружение
- Почему контейнер убит с exit 137 / OOMKilled, и как heap JVM соотносится с лимитом контейнера?
- Как Git Bash переписывает пути (`MSYS_NO_PATHCONV`), и почему его нельзя включать глобально?
- Почему на Windows `Argument list too long` при длинных аргументах python, и почему `:` в имени файла на NTFS — не файл?
- Зачем `set -E` в bash-скриптах с `trap ... ERR` и функциями?
- Почему хвостовое `:` в classpath опасно (пустой элемент = текущий каталог)?
- Почему Jackson 3 (Spring Boot 4) отвергает JSON без примитивного поля, и как это обойти?
