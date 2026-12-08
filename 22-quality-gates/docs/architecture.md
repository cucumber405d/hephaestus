# 22 — как устроено

## Профиль `quality` корневого POM

Один профиль на весь монорепо (все Maven-подпроекты наследуют корневой POM). Без `-Pquality` в эффективном POM нет
ни Error Prone, ни PIT — проверяет `scripts/gate.sh` (эффективные POM с профилем и без) и `scripts/test/pom-check.sh`.

```
javac (forked, -J--add-exports jdk.compiler/...)        ← Error Prone лезет во внутренности javac (JDK 25)
  -Xplugin:ErrorProne ${quality.errorprone.args}       ← по умолчанию -XepAllErrorsAsWarnings
      -XepExcludedPaths:.*/target/generated-(test-)?sources/.* ← OpenAPI generator, MapStruct: не наш код
      -Xep:NullAway:${quality.nullaway.level}           ← по умолчанию WARN
      -XepOpt:NullAway:AnnotatedPackages=de.ibikus.appa.hephaestus
  annotationProcessorPaths: error_prone_core, nullaway  ← combine.children="append": процессоры модулей остаются
default-testCompile: те же аргументы, но NullAway:OFF   ← в тестах null передают нарочно
pitest-maven (phase verify): skip ${quality.pit.skip} (по умолчанию true), targetClasses/Tests, excluded *MapperImpl, *IT,
  mutationThreshold ${quality.pit.threshold}, failWhenNoMutations=false
```

PIT под профилем по умолчанию **выключен** (`quality.pit.skip=true`): на подпроекте со Spring-тестами он идёт часами,
а отчёту по монорепо нужен только компилятор. Строгость — только свойствами: 02 задаёт `quality.pit.skip=false`,
`quality.errorprone.args` пустым (ошибки Error Prone — ошибки),
`quality.nullaway.level=ERROR`, `quality.pit.threshold=95` и мутирует домен и сервисы приложения (адаптеры — нет: их
проверяют интеграционные тесты со Spring и Testcontainers, которые PIT не гоняет).

**Ловушка слияния списков Maven.** Дочерний `<compilerArgs>` без атрибутов сливается с родительским *по позиции* —
аргументы модуля затирали аргументы профиля. Поэтому модули со своими `compilerArgs`/`annotationProcessorPaths`
(01/next, 02/catalog, 18/catalog) пишут `combine.children="append"`; `pom_modules_check.py` следит за этим. А
переопределение `default-testCompile` в профиле (`combine.self="override"`) отрезало `--enable-preview` у 01/next —
модуль возвращает его своим профилем с тем же id `quality` (Maven активирует профили с одинаковым id во всех POM).

## Null-безопасность в 02

Каждый пакет 02 — `@NullMarked` (`package-info.java`): всё не-null, пока не сказано `@Nullable`. Необязательное
(описание товара, фильтры поиска, `If-Match`, тело ответа Spring) помечено `@Nullable`; NullAway требует проверки
перед разыменованием. JSpecify — `provided`, только аннотации; ArchUnit разрешает их домену как «почти JDK».

## Отчёт по монорепо

`report.sh` — `clean test-compile -Pquality` по каждому `NN-*/pom.xml` с принудительным режимом предупреждений
(`-Dquality.nullaway.level=WARN -Dquality.errorprone.args=-XepAllErrorsAsWarnings` — свойства командной строки
сильнее свойств POM, так и 02 попадает в отчёт). `report.py` разбирает строки `[WARNING] Файл.java:[строка,колонка]
[ИмяПроверки] …`: имя с заглавной — Error Prone (`[deprecation]` с маленькой — lint javac, не считается); одна позиция
и проверка считаются один раз (javac повторяет ошибки в сводке).

## SonarQube

```
sonar.sh 02-rest-service
  docker compose up (compose.yaml: Community 26.11, H2, без томов)   | CI: сервисный контейнер, SONAR_SKIP_COMPOSE=1
  ждать api/system/status = UP
  admin/admin → сгенерированный пароль (target/sonar-state, 0700; curl -K конфиг и --data-urlencode password@файл — пароль не в argv)
  quality gate из sonar/quality-gate.json → set_as_default        (Sonar way ← default на время пересоздания)
  токен GLOBAL_ANALYSIS_TOKEN → SONAR_TOKEN только в окружении сканера
  mvnw clean verify sonar-maven-plugin:sonar   (clean: JaCoCo дописывает в jacoco.exec; покрытие — JaCoCo XML из verify: unit + IT)
  report-task.txt → api/ce/task (ждать SUCCESS) → api/qualitygates/project_status → sonar_gate.py → exit 0/1
```

Gate — на весь код (не только новый: Community без веток и PR-декорации): покрытие ≥ 90, рейтинги надёжности и
безопасности A. Ключи метрик — режима MQR (по умолчанию в Community Build).

## Renovate

GitHub App читает `renovate.json`: `config:recommended` (Maven, GitHub Actions, Dockerfile, Compose, …), плюс
regex-manager для `platform/apps/values.yaml` — версии чартов и образов платформы помечены комментариями
`# renovate: datasource=… depName=…`. Расписание — понедельник до 6 утра, не больше 5 открытых PR; группы: Actions,
Maven-плагины, инструменты качества (Error Prone, NullAway, PIT, сканер — проверяются вместе строгим 02). Автомержа
нет: CI запускается по путям, у обновления чарта платформы зелёного CI может не быть вовсе.

## CI

`.github/workflows/22-quality-gates.yml`: `checks` (фикстуры, профиль, `renovate-config-validator`), `strict-02`
(`verify -Pquality`, отчёт PIT — артефакт), `sonar` (сервисный контейнер, `sonar.sh`). Запускается на изменения 22,
02, корневого POM, `01-modern-java/next/pom.xml`, `renovate.json` и самого workflow.

**Процессоры аннотаций на classpath.** Явный `annotationProcessorPaths` (профиль добавляет Error Prone и NullAway)
выключает поиск процессоров javac на classpath: Lombok, `spring-boot-configuration-processor`, `hibernate-jpamodelgen`,
объявленные только зависимостью, под `-Pquality` молча не запустятся. Сейчас таких модулей нет; `pom_modules_check.py`
предупреждает (WARN), если появятся, — их надо объявить в `annotationProcessorPaths` модуля с `combine.children="append"`.

**JSpecify** объявляет сам модуль, который аннотирован (02/catalog; версию задаёт Spring Boot). Профиль её не
добавляет: прямая зависимость `provided` в профиле меняла бы scope транзитивной JSpecify от spring-core только под
`-Pquality`.
