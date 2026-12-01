# 18-fast-startup — design

## Зачем

Корневая спецификация: «Старт и производительность — GraalVM native, CDS/AOT cache, JFR/JMC, G1 vs ZGC». Цель
проекта — охват технологий для учебника и собеседований. В 03 CDS/AOT/native явно отложены сюда; в 01 есть ссылки
на JEP 483 и JFR (pinning). Вопрос подпроекта: **откуда берётся быстрый старт Java-сервиса, чего он стоит и зачем он
нужен в Kubernetes** — показать на одном настоящем сервисе, с цифрами.

## Цели / не-цели / анти-цели

**Цели**
- Один сервис — копия REST-каталога из 02 (JPA/Hibernate со Specifications, MapStruct, springdoc, ETag,
  merge-patch, идемпотентность, PostgreSQL) — в **четырёх вариантах запуска** из одного кода:
  1. `jvm` — распакованный jar (`-Djarmode=tools extract`), обычная JVM 25;
  2. `aot` — то же + **AOT cache** (JEP 483/514/515) из тренировочного прогона;
  3. `aot-spring` — Spring AOT processing (`-Dspring.aot.enabled=true`, сгенерированные bean definitions) +
     AOT cache;
  4. `native` — GraalVM Native Image (GraalVM Community 25, Spring Boot `-Pnative`).
- **Замеры** (`scripts/bench.sh`, Docker, фиксированные лимиты CPU/памяти): время до готовности, RSS после старта
  и после нагрузки, размер образа, пропускная способность и p99 после прогрева, **кривая прогрева** (запросы/с
  по 5-секундным окнам первой минуты: JIT разгоняется, native ровный), время сборки.
- **Тренировочный прогон AOT cache в двух режимах:** только старт (`-Dspring.context.exit=onRefresh`) и старт +
  нагрузка (профили методов JEP 515 записываются лишь с трафиком) — сравнить.
- **G1 против ZGC** (generational, JDK 25) на варианте `jvm` под нагрузкой: p99, пропускная способность, RSS,
  паузы из JFR; при малом лимите памяти — и Serial как контрольная точка.
- **JFR:** запись во время нагрузки, скрипт выжимки (`jfr summary`, горячие методы, аллокации, GC-паузы);
  инструкция JMC в документации; JFR в native (`--enable-monitoring=jfr`) — хотя бы проверить, что работает.
- **Учение на kind** («зачем это в проде»): все четыре варианта на платформе, нагрузка через Gateway, в момент T
  масштабирование 1 → 4 реплики (имитация решения HPA/KEDA из 12); мерим время от создания пода до Ready,
  запросы с ошибкой или задержкой за это окно; startupProbe и лимиты памяти подобраны под каждый вариант
  (native — 128 Mi и меньше, JVM — нет).
- Платформа: Argo CD Application за флагом `fastStartup: false`; CI: verify, сборка всех четырёх образов
  (включая native), smoke всех вариантов, публикация на main.

**Не цели**
- Quarkus (отдельный подпроект позже), CRaC (упоминание в заметках), Oracle GraalVM и PGO (заметки), Paketo
  Buildpacks как основной путь (заметки; по желанию один вариант для сверки).
- Точные бенчмарки в CI: раннеры шумные — в CI только smoke и сам факт сборки; цифры — с ноутбука Дмитрия.
- Изменения в 02.

**Анти-цели**
- Таблица цифр без объяснения, откуда разница (что именно кэширует AOT cache, что делает Spring AOT, что
  «замораживает» native — closed world, build-time init).
- Сравнение на разных кодах/зависимостях — все варианты из одного коммита и одного набора зависимостей.
- Native, который «собрался», но ломается на запросах: каждый вариант проходит один и тот же API-smoke.

## Подходы (выбор Дмитрия)

- Сервис: **копия каталога из 02** (выбрано) против нового искусственного сервиса с reflection-ловушками.
  Каталог уже содержит «неудобные» для native места (springdoc, Hibernate, Jackson merge-patch).
- Quarkus: **без** (выбрано), позже отдельно.
- Где мерить: **локально + учение на kind** (выбрано) против только локально.
- Сборка вариантов: **многостадийные Dockerfile, по одному на вариант** (выбрано). Jib не умеет запускать
  приложение во время сборки (тренировочный прогон), Buildpacks скрывают механику и меняют условия замера (свой
  JRE и memory calculator), AOT cache на старте пода портит первый старт.

## Состав

```
18-fast-startup/
  pom.xml                     # parent: hephaestus-parent; модуль catalog
  catalog/                    # копия 02/catalog, пакет de.ibikus.appa.hephaestus.fs.catalog, артефакт fs-catalog
    src/main/resources/META-INF/native-image/…   # только если hints нельзя выразить кодом
  docker/
    jvm.Dockerfile  aot.Dockerfile  aot-spring.Dockerfile  native.Dockerfile
  compose.yaml                # postgres + catalog (образ по переменной VARIANT)
  scripts/
    e2e.sh                    # API-smoke против каждого варианта
    bench.sh                  # замеры, target/bench/results.md
    gc.sh                     # G1 / ZGC (/ Serial) на варианте aot
    jfr.sh                    # запись и выжимка JFR
    deploy-local.sh  scale-drill.sh
    test/…                    # самопроверки разборщиков (фикстуры выводов docker stats / нагрузки)
  k8s/                        # kustomize: CNPG cluster, 4 Deployment + Service, HTTPRoute
  docs/ start.md architecture.md learning-notes.md
```

Образы: `hephaestus/fs-catalog:<variant>` локально, `ghcr.io/cucumber405d/hephaestus/fs-catalog-<variant>` в CI.
Порт сервиса в Compose 18080 (как у 16/17), namespace `hephaestus-18`, хост `fs.localtest.me`
(`/jvm/…`, `/aot/…`, `/aot-spring/…`, `/native/…` через HTTPRoute с переписыванием префикса — моё).

## Как устроено (решения, мои — помечены)

- **Тренировочный прогон и база (моё, после проверки строителем).** `onRefresh` поднимает контекст целиком, а
  Hibernate и Flyway при старте ходят в БД. Обойти это профилем `training` нельзя для `aot-spring`: Spring AOT
  фиксирует набор бинов и условия (`spring.flyway.enabled` и т. п.) на этапе `process-aot`, профиль на
  тренировке уже ничего не выключит. Чтобы все варианты тренировались одинаково, **все AOT-кэши строятся против
  настоящей БД** скриптом `scripts/build-images.sh`: (1) `docker build` образа приложения без кэша (распакованный
  jar; для `aot-spring` — с результатом `process-aot` по умолчанию); (2) Compose поднимает PostgreSQL, запускает
  этот образ с `-XX:AOTCacheOutput=/cache/app.aot` и `-Dspring.context.exit=onRefresh` (режим «только старт»)
  либо без exit, с нагрузкой и остановкой (режим «старт + нагрузка»); (3) `docker cp` кэша и финальный образ
  `FROM` первого + `COPY app.aot`. Тот же JDK и тот же classpath — иначе кэш молча не используется; проверка —
  `-Xlog:aot` в smoke (строка о загрузке кэша обязательна). CI делает то же (Compose есть на раннере).
- **Варианты тренировки (моё):** режим «старт + нагрузка» — только для `aot`, отдельный образ `aot-trained` и
  отдельная колонка в bench (полный набор замеров); `aot-spring` — только «старт»; на kind — четыре основных
  варианта.
- **Базовые образы (моё):** JVM-варианты — `eclipse-temurin:25-jre` (тот же, что `jre.image` проекта), сборка —
  `eclipse-temurin:25-jdk` + `./mvnw`; native — сборка в `ghcr.io/graalvm/native-image-community:25`, рантайм
  — минимальный образ (`gcr.io/distroless/base-debian12` или подобный, с glibc), без JVM. Пользователь 1000,
  read-only rootfs как у остальных сервисов.
- **Native hints:** `RuntimeHintsRegistrar` в коде там, где Spring/библиотеки не покрывают (springdoc,
  ресурсы, Jackson-типы merge-patch); тест `RuntimeHintsPredicates` на каждый hint. Что пришлось подсказывать и
  почему — главы learning-notes. Сборка native — только в Docker (на Windows GraalVM не ставим).
- **Spring AOT на JVM (`aot-spring`):** `process-aot` в сборке, запуск с `-Dspring.aot.enabled=true`;
  ограничения (фиксированные профили и `@ConditionalOnProperty` на момент сборки) — в заметки.
- **Замеры (моё):** каждый вариант — 5 холодных стартов (новый контейнер, медиана и разброс); готовность —
  первое 200 от `/actuator/health/readiness`, отсчёт от `docker start`, плюс «Started … in» из лога; нагрузка —
  генератор в контейнере в той же docker-сети (oha или k6 — строитель), смешанный профиль: чтение списка с
  фильтром, чтение по id с ETag, создание с Idempotency-Key; лимиты: 2 CPU, 512 MiB (native — ещё прогон с
  128 MiB). Результаты — markdown-таблица + сырые данные (CSV) в `target/bench/`.
- **GC (моё, после проверки строителем).** В JDK 25 AOT cache с ZGC не работает (объекты кэша несовместимы с
  ZGC; снято в JDK 26, JEP 516) — поэтому сравнение G1 / ZGC / Serial идёт на варианте `jvm`, а отдельный прогон
  `aot` + ZGC показывает находку «кэш не загружен» (строка `-Xlog:aot`). Второе: при лимите < 2 CPU или
  < 1792 MiB JVM не считает машину «серверной» и **молча выбирает Serial**, а не G1. Основной bench поэтому
  закрепляет `-XX:+UseG1GC` на всех JVM-вариантах, а эргономика по умолчанию — отдельная строка таблицы и
  глава заметок. Цифры GC — из нагрузки + паузы из JFR (`jdk.GarbageCollection`); одинаковый `MaxRAMPercentage`.
- **Учение на kind (моё):** 4 Deployment в `hephaestus-18`, одна БД (CNPG); `scale-drill.sh` на каждый вариант:
  постоянная нагрузка через Gateway → `kubectl scale --replicas=4` → ждём Ready → время каждого нового пода от
  `creationTimestamp` до Ready, ошибки/p99 за окно. startupProbe: native — `periodSeconds: 1`, JVM —
  `failureThreshold` с запасом; лимиты памяти по замерам bench. Цифры шумные — таблица с оговоркой.

## Готово — это (моё, после проверки строителем)

Скрипты и самопроверки пишет агент; цифры — только с машины Дмитрия. Перед merge — контрольная точка: Дмитрий
одним циклом прогоняет `bench.sh`, `gc.sh`, `scale-drill.sh`, агент читает результаты и пишет таблицы и разбор в
learning-notes и ADR-0024 (по данным, не до них). Без этих цифр подпроект не закрыт.

## Тесты

- Каталог: тесты 02 переезжают как есть (поведение API не меняется), плюс `RuntimeHintsTest`.
- Native: тот же API-smoke `e2e.sh` против native-контейнера (а не `nativeTest` — слишком долго; моё); smoke
  каждого JVM-варианта проверяет, что AOT cache реально загружен (строка лога).
- Самопроверки разборщиков скриптов (как reconcile-fixture в 16/17).

## Версии

JDK 25 (Temurin), Spring Boot 4.1.2, GraalVM Community 25 (Spring Boot 4 требует GraalVM 25+), Native Build Tools —
версия из Spring Boot BOM; генератор нагрузки — закрепить при реализации.

## Решения → ADR

- 0023 — образы 18 собираются Dockerfile (тренировочный прогон в сборке), а не Jib/Buildpacks.
- 0024 — путь ускорения старта по умолчанию: AOT cache на JVM; native — когда важны память и старт (scale-to-zero,
  CLI, функции), с ценой: время сборки, closed world, hints, без JIT-пика.

## Документация и CI

README, `docs/start.md`, `docs/architecture.md` (варианты, что где кэшируется, схема сборки), `docs/learning-notes.md`
(таблицы bench/GC/scale, разбор «откуда разница», грабли native, JFR/JMC, CRaC/Leyden/Buildpacks/PGO для
сравнения), ADR, вопросы в `docs/textbook/questions.md`. CI `18-fast-startup.yml`: verify → images (4 варианта,
native — отдельный job) → e2e по всем → publish на main (`fail-fast: false`, кэш Maven подпроекта).

## За строителем

Генератор нагрузки (oha / k6 / wrk2), точный рантайм-образ native, формат CSV, разметка HTTPRoute, сброс БД между
прогонами bench, размер раннера для native-сборки в CI. `aot-trained` собирается только локально (не в CI).
