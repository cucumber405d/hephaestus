# 22 — Quality gates: заметки и цифры

Все цифры — 2026-12-07, ноутбук Dmitry (Windows, JDK 25), n=1.

## 02-rest-service: до и после

| | до | после |
|---|---:|---:|
| Находки NullAway (режим предупреждений) | 29 | 0 |
| Находки Error Prone (ERROR-уровень и предупреждения) | 0 | 0 |
| PIT, весь модуль (с адаптерами, с IT вне PIT) | 469 мутантов, 40 % | — (адаптеры исключены) |
| PIT, домен + сервисы приложения | 75 мутантов, 68 убито (91 %), покрытие строк 92 % | 74 убито (99 %), сила тестов 100 % |
| Покрытие JaCoCo (unit + IT) в SonarQube | — | 90,4 % |

- **29 находок NullAway** — почти все «возвращаю/передаю null туда, где тип не-null»: преобразователи MapStruct
  (`default X f(Y y)` с `null` на входе), необязательные параметры контроллера, тело ответа в
  `ResponseEntityExceptionHandler`, описание товара. Исправлено аннотациями `@Nullable` там, где null — законное
  значение, а не подавлением.
- **Бага не нашлось — и это тоже результат.** Сначала я записал «PATCH, удаляющий цену, падал NPE → 500»; финальное
  ревью опровергло: `MergePatchParser` не даёт удалить цену и категорию (400), а конструктор `NewItem` и `Money.of`
  и так бросали `InvalidValueException` на null. NullAway потребовал другого: передать `@Nullable` в не-null параметр
  конструктора нельзя — появилась фабрика `NewItem.of(...)` с явной проверкой, тест
  `patchRemovingARequiredFieldIsInvalid` фиксирует 400. Вывод: в хорошо защищённом коде NullAway переносит защиту из
  рантайма в типы, а не ловит падения.
- **Слепое пятно — сгенерированный код.** Пакеты OpenAPI (`…web.api`, `…api.model`) входят в `AnnotatedPackages`, их
  файлы исключены из анализа (`-XepExcludedPaths`), но сигнатуры NullAway принимает как есть: геттер DTO без
  `@Nullable` — «не-null», хотя для отсутствующего поля JSON он вернёт null. `TreatGeneratedAsUnannotated` не спасает:
  к неаннотированному коду NullAway оптимистичен так же. Закрыть может только генератор, который пишет `@Nullable`
  для необязательных полей, — до тех пор обработку отсутствующих полей проверяют тесты контроллера.
- **Почему 40 % на всём модуле — не приговор.** PIT гоняет только быстрые unit-тесты (IT со Spring и
  Testcontainers исключены `*IT`: каждый мутант — новый контекст и контейнеры, часы). Адаптеры проверяют IT, поэтому
  мутанты там «выживают» без шанса быть убитыми. Честная мера — там, где тесты есть: домен и сервисы.
- **Кто выжил при 92 % покрытия** — граничные условия: `signum() < 0` против `<= 0` (нулевая цена), `min > max`
  против `>=`, длина ключа идемпотентности `> 100` против `>= 100`, длина описания, размер страницы 1, и PATCH в
  несуществующую категорию (удалённый вызов проверки не ловился ни одним тестом). Строки исполнялись — пределы не
  проверялись. Семь граничных тестов — 99 %. Последний выживший — `CatalogConfiguration.clock()` (конфигурация Spring,
  её исполняет только IT).
- **Порог 95** = измерено, округлено вниз до 5: запас на один-два новых мутанта, но падение «по-настоящему» ловится.

## Отчёт по монорепо (Error Prone + NullAway, режим «только предупреждения»)

`scripts/report.sh` — `clean test-compile -Pquality` по каждому Maven-подпроекту, без тестов и PIT; 01 — на JDK 27
(`JDK27_HOME`). NullAway считает весь наш код аннотированным (`AnnotatedPackages=de.ibikus.appa.hephaestus`), поэтому
его числа — верхняя оценка: без `@Nullable` каждое «может быть null» — находка. Тесты NullAway не проверяет.
Прогон 2026-12-07, ~7 минут, ни одна сборка не сломалась:

| Subproject | Build | NullAway | Error Prone | Top Error Prone checks |
|---|---|---:|---:|---|
| 01-modern-java | ok | 0 | 6 | StringCaseLocaleUsage 3, DistinctVarargsChecker 1, InlineFormatString 1 |
| 02-rest-service | ok | 0 | 0 | |
| 03-containers-ci | ok | 7 | 1 | CanonicalDuration 1 |
| 06-service-communication | ok | 12 | 2 | AddressSelection 2 |
| 07-security | ok | 14 | 3 | AddressSelection 3 |
| 08-resilience | ok | 8 | 3 | MissingSummary 1, NonAtomicVolatileUpdate 1, StringCaseLocaleUsage 1 |
| 09-events-kafka | ok | 7 | 1 | NotJavadoc 1 |
| 10-outbox-saga | ok | 15 | 7 | MissingSummary 5, StringCaseLocaleUsage 2 |
| 11-observability | ok | 29 | 13 | MissingSummary 5, StringCaseLocaleUsage 4, StringSplitter 4 |
| 13-modular-monolith | ok | 13 | 9 | AddressSelection 7, MissingSummary 1, StringConcatToTextBlock 1 |
| 14-contracts-grpc | ok | 13 | 5 | AddressSelection 2, MissingSummary 2, JavaInstantGetSecondsGetNano 1 |
| 15-cdc-debezium | ok | 13 | 5 | AddressSelection 2, MissingSummary 2, JavaInstantGetSecondsGetNano 1 |
| 16-cqrs-event-sourcing | ok | 29 | 6 | AddressSelection 2, MissingSummary 2, JavaInstantGetSecondsGetNano 1 |
| 17-workflow-orchestration | ok | 15 | 0 | |
| 18-fast-startup | ok | 30 | 0 | |
| 19-service-mesh | ok | 14 | 2 | AddressSelection 2 |
| **Total** | 0 failed | 219 | 63 | AddressSelection 20, MissingSummary 18, StringCaseLocaleUsage 10 |

Что видно:

- **02 — ноль**: там всё исправлено и включён строгий режим (ошибки ломают сборку). Остальные подпроекты — только
  отчёт (не-цель 22).
- **AddressSelection** — `InetAddress.getByName`/`new InetSocketAddress(host, …)` с именем, которое может разрешиться в
  несколько адресов (IPv4/IPv6); в тестах с `localhost` это обычно шум, в проде — реальный выбор адреса.
- **MissingSummary** — javadoc без первой фразы-резюме; стиль, не баг.
- **StringCaseLocaleUsage** — `toUpperCase()`/`toLowerCase()` без `Locale.ROOT`: классика «турецкой i».
- **NonAtomicVolatileUpdate** (08) — `volatile x++` не атомарен; вот это стоит прочитать.
- Ловушки, найденные по дороге: инкрементальная сборка пропускает неизменённые файлы — без `clean` их находки
  теряются; профиль, переопределяющий аргументы `default-testCompile`, отрезал `--enable-preview` у 01/next — модуль
  возвращает его профилем с тем же id `quality`.

## Подложенные провалы (каждая проверка доказана красной)

| Проверка | Как сломали | Что ответила |
|---|---|---|
| NullAway ERROR в 02 | класс с `return value.length()` при `@Nullable String value` | `[NullAway] dereferenced expression 'value' is @Nullable`, compile FAILED |
| PIT | `-Dquality.pit.threshold=100` при 99 % | `Mutation score of 99 is below threshold of 100` |
| Quality gate SonarQube | `SONAR_COVERAGE_MIN=99` | `coverage = 90.4 (fails when LT 99)`, exit 1 |
| CI: фикстура отчёта | случайно: логи-образцы не попали в Git (`*.log` в `.gitignore`) | job `checks` красный — ровно то, что фикстура и должна ловить |

## SonarQube Community

- Образ ~1 ГБ, старт ~1–2 минуты, ~2–3 ГБ памяти; встроенная H2 — «только для оценки», но для разового анализа
  достаточно, и `down` возвращает чистый сервер.
- Пароль `admin/admin` сервер требует сменить — скрипт делает это API и хранит новый у себя; токен анализа — только в
  окружении сканера. В логах сканера и CI секретов нет (проверено поиском).
- Community анализирует одну ветку: условия gate — на весь код, а не на «новый код» (у PR нет своего анализа).
- Режим MQR (по умолчанию в Community Build): рейтинги — `software_quality_reliability_rating` и
  `software_quality_security_rating`, а не `reliability_rating`/`security_rating` Standard Experience.

## Renovate

- GitHub App, а не свой запуск в Actions: не нужен токен с правами на PR, расписание и Dependency Dashboard — на
  стороне сервиса. Цена — сервис видит репозиторий (публичный — не проблема) и ставится руками один раз.
- Без автомержа: CI запускается по путям, обновление чарта платформы (`values.yaml`) тогда не запускало ни одной
  сборки. Позже путь `platform/**` добавили во многие workflow, но каждый поднимает лишь свою часть платформы.
- Версии платформы — не в `pom.xml` и не в Dockerfile: Renovate находит их только по комментариям
  `# renovate:` (regex-manager). Ловушка: те же имена ключей есть в `components:` — комментарии должны стоять только в
  `versions:` (иначе regex ловит `strimzi: false`).

## E2E на kind в CI (обзор 04–21)

Unit- и интеграционные тесты (Testcontainers) есть у каждого Maven-подпроекта; кластер kind поднимают шесть:

| Подпроект | Job, таймаут | Что проверяет |
|---|---|---|
| 04-k8s-basics | `smoke`, 25 мин | Catalog из образа 03 руками в kind: Deployment, Service, ConfigMap/Secret, probes |
| 05-platform-gitops | `smoke`, 40 мин | платформа через Argo CD (App-of-Apps) из Git, профиль minimal |
| 12-scaling-operations | `e2e`, 75 мин | пик Gatling, KEDA масштабирует по лагу, сага сходится (`peak.sh`, сверка) |
| 19-service-mesh | `e2e`, 75 мин | Istio Ambient: mTLS, авторизация, outlier/ретраи waypoint; учения |
| 20-progressive-delivery | `e2e`, 90 мин | Argo Rollouts: canary 10→30→60 %, анализ метрик, автооткат; SLO-алерты |
| 21-supply-chain-secrets | `e2e`, 90 мин | подписи и допуск Kyverno, секреты OpenBao/ESO, ротация, TLS |

Что они ловили (из истории PR): порядок волн Argo CD (дедлок HTTPRoute в 19/20), бит исполнения скриптов из Windows,
флейки kind-action и Maven Central (429) — повтор, а не правка. Нового E2E 22 не строит: его проверки — сборочные.
