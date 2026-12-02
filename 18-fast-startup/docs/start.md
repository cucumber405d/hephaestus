# 18 — запуск

## Что нужно

JDK 25, Docker (для native — 8+ ГБ памяти Docker Desktop: native-image брал до 13,6 ГБ), curl, python3; для
платформы — kind, kubectl. GraalVM на машине не нужна: native собирается в контейнере
`ghcr.io/graalvm/native-image-community:25`.

## Сборка и тесты

```bash
./mvnw -f 18-fast-startup/pom.xml clean spotless:apply verify   # тесты каталога из 02 + NativeHintsTest
```

## Образы и smoke

```bash
18-fast-startup/scripts/build-images.sh all              # jvm aot aot-spring native aot-trained
VARIANTS="jvm native" 18-fast-startup/scripts/e2e.sh     # один и тот же API-smoke против каждого варианта
VARIANT=native docker compose -f 18-fast-startup/compose.yaml --profile app up -d   # руками, порт 18080
```

Каждый AOT-кэш проверяется `-XX:AOTMode=on`: JVM не стартует, если кэш непригоден (другая JDK, другой classpath,
другой GC). Время сборки — `target/build-times.csv`.

## Замеры

```bash
18-fast-startup/scripts/bench.sh                 # 5 холодных стартов, прогрев, req/s, p99, RSS; native и в 128 МиБ
18-fast-startup/scripts/gc.sh                    # G1 / ZGC / Serial, GC «без флага», AOT cache с ZGC
18-fast-startup/scripts/jfr.sh aot               # запись JFR под нагрузкой + выжимка; .jfr открыть в JMC
18-fast-startup/scripts/memory-probe.sh serial hephaestus/fs-catalog:jvm "-XX:+UseSerialGC"   # NMT против docker stats
18-fast-startup/scripts/test/bench-report-fixture.sh   # самопроверки разборщиков (и jfr-, scale-)
```

Результаты: `target/bench/<время>/results.md`, `target/gc/…`, `target/jfr/…`. Цифры с ноутбука: сравнивать
варианты внутри одного прогона, медианы, а не один старт. Контейнеры идут без swap (`--memory-swap` =
`--memory`), иначе нехватка памяти не видна; «память» — `docker stats`, вместе со страничным кэшем записей JFR.

## На платформе (kind)

```bash
18-fast-startup/scripts/deploy-local.sh          # образы в kind, CNPG, четыре варианта рядом
18-fast-startup/scripts/scale-drill.sh           # нагрузка, масштабирование 1 -> 4, до Ready каждого нового пода
curl -H 'Host: fs.localtest.me' http://127.0.0.1/native/api/items
```

Через Argo CD — флаг `fastStartup` в `platform/apps/values*.yaml`.

## JDK Mission Control

`jfr.sh` кладёт `.jfr` в `target/jfr/<время>-<вариант>/`. JMC (отдельная загрузка, например из Adoptium или
Oracle) → File → Open: Method Profiling (горячие методы), Memory → Allocations, Garbage Collections (паузы),
Threads (виртуальные потоки и их carrier'ы). Запись native открывается так же.
