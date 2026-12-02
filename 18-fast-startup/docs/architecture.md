# 18 — архитектура

## Варианты: что делается заранее

```mermaid
flowchart LR
    src[один коммит<br/>catalog] --> jar1[jar]
    src --> jar2[jar + Spring AOT<br/>-Pspring-aot]
    src --> jar3[jar + Spring AOT<br/>+ native-конфиг<br/>-Pnative]
    jar1 --> jvm[jvm<br/>распакованный jar на JRE 25]
    jar1 --> aot[aot<br/>+ AOT cache: старт]
    jar1 --> aott[aot-trained<br/>+ AOT cache: старт + 30 с нагрузки]
    jar2 --> aots[aot-spring<br/>+ AOT cache: старт]
    jar3 --> nat[native<br/>native-image в контейнере GraalVM CE 25]
```

| Вариант | Что сделано до запуска | Что остаётся на старте |
|---|---|---|
| `jvm` | ничего | загрузка и линковка ~20 тыс. классов, разбор конфигурации Spring, создание бинов, JIT с нуля |
| `aot` | **AOT cache**: классы уже загружены и слинкованы, часть объектов кучи заархивирована | разбор конфигурации Spring, создание бинов, JIT с нуля |
| `aot-spring` | AOT cache + **Spring AOT**: определения бинов сгенерированы кодом на сборке (без сканирования, без рефлексии условий) | создание бинов, JIT с нуля |
| `aot-trained` | как `aot` + **профили методов** (JEP 515) из 30 с нагрузки | то же; JIT может сразу знать «горячие» методы |
| `native` | всё: closed world, анализ достижимости, компиляция в машинный код, часть инициализации — на сборке | открыть порт и подключиться к БД |

## Сборка образов (`scripts/build-images.sh`)

```mermaid
sequenceDiagram
    participant H as хост (mvnw)
    participant B as образ *-base
    participant P as PostgreSQL (Compose)
    participant F as финальный образ
    H->>H: clean package (+ -Pspring-aot / -Pnative)
    H->>B: docker build jvm.Dockerfile (jar → extract)
    B->>P: тренировочный запуск, -XX:AOTCacheOutput, onRefresh (или нагрузка k6)
    Note over B: на выходе вторая JVM собирает кэш (нужно 2 ГиБ)
    B-->>H: docker cp app.aot
    H->>F: docker build aot.Dockerfile (FROM base + COPY app.aot)
    F->>P: проверка: -XX:AOTMode=on (иначе JVM не стартует)
```

- Тренировка идёт **против настоящей БД**: Hibernate и Flyway ходят в базу при старте, а Spring AOT фиксирует набор
  бинов на сборке — профилем «без БД» тренировку `aot-spring` не обмануть.
- Кэш работает только с той же JDK, тем же classpath (поэтому распакованный jar) и **тем же GC**; размер кучи может
  отличаться. Образы JVM закрепляют G1 (см. learning-notes: Serial и архивные объекты кучи).
- Native: jar `-Pnative` распаковывается, в classpath — `META-INF/native-image` (свойства шага AOT: главный класс,
  `--no-fallback`; метаданные библиотек), классы приложения и `lib`; **не** корень jar с загрузчиком Spring Boot.
  `--static-nolibc` (в distroless нет zlib), `--enable-monitoring=jfr`.

## Платформа

Четыре Deployment `catalog-<variant>` рядом в `hephaestus-18` на одной БД (CNPG `fs-db`), маршрут
`fs.localtest.me/<variant>/…` с отрезанием префикса. Ресурсы и пробы — по замерам: native — 64/128 Mi, JVM — 384/640 Mi с запасом
старта на 3 минуты; пробы у всех раз в секунду — иначе учение мерит период проб, а не старт. `scale-drill.sh` гоняет k6 подом против
Service варианта (трафик только в Ready-поды) и масштабирует 1 → 4.
