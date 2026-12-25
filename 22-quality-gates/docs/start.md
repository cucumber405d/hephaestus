# 22 — запуск

## Что нужно

JDK 25 (для 01 — ещё JDK 27), Docker (SonarQube ~2–3 ГБ памяти), curl, python3. Maven — через `./mvnw`.

## Строгий 02 и PIT

```bash
./mvnw -f 02-rest-service/pom.xml verify -Pquality       # ~5–8 мин: тесты, Error Prone, NullAway, PIT (порог 95)
# отчёт PIT: 02-rest-service/catalog/target/pit-reports/index.html
./mvnw -f 02-rest-service/pom.xml verify                 # без профиля — обычная сборка, без анализаторов
```

Любой другой подпроект — в режиме предупреждений (находки в логе, сборка не падает):

```bash
./mvnw -f 08-resilience/pom.xml clean test-compile -Pquality
```

## Отчёт по монорепо

```bash
export JDK27_HOME="$(ls -d /c/Program\ Files/Eclipse\ Adoptium/jdk-27* | head -1)"   # Git Bash; для 01
22-quality-gates/scripts/report.sh                       # ~7 мин, все подпроекты с pom.xml
22-quality-gates/scripts/report.sh 08-resilience         # только 08 (таблица — по всем имеющимся логам)
cat 22-quality-gates/target/report/report.md
```

## SonarQube

```bash
22-quality-gates/scripts/sonar.sh 02-rest-service         # ~10 мин (первый раз + образ ~1 ГБ); exit 1 — gate красный
SONAR_COVERAGE_MIN=99 22-quality-gates/scripts/sonar.sh 02-rest-service   # нарочно красный
docker compose -f 22-quality-gates/compose.yaml down      # всё забыть (данных и пароля больше нет)
```

UI — http://localhost:9000, логин `admin`, пароль — в `22-quality-gates/target/sonar-state/admin-password` (только
у вас на диске). Повторный запуск берёт его оттуда; после `down` скрипт сгенерирует новый.

## Лицензии зависимостей

```bash
22-quality-gates/licences/licences.sh                    # все подпроекты с pom.xml, ~3 мин (первый раз ~8)
22-quality-gates/licences/licences.sh 02-rest-service    # только 02, ~10 с
22-quality-gates/licences/fixture-test.sh                # правила на маленьких SBOM: GPL, AGPL, OR, AND, исключения
```

Проверка остановилась? Прочитать текст лицензии, а не только её название. Лицензия подходит — название в `names` или
исключение с причиной в `exceptions.json`; не подходит — другая библиотека. Политика и причины —
[ADR-0048](../../docs/adr/0048-licence-allow-list.md); это инженерная политика, не юридическая консультация.

## Проверки без Maven

```bash
22-quality-gates/scripts/test/pom-check.sh               # профиль quality: append, исключения, NullAway off в тестах
22-quality-gates/scripts/test/report-fixture.sh          # report.py на образцовых логах
22-quality-gates/scripts/test/sonar-fixture.sh           # вердикт gate: OK / ERROR / мусор
22-quality-gates/scripts/test/twelve-factor-check.sh     # 12 факторов: все сервисы и манифесты + фикстуры (~5 с)
npx --yes --package renovate -- renovate-config-validator --strict   # renovate.json
```

## Renovate

Один раз после merge: установить **Renovate** GitHub App на репозиторий (github.com/apps/renovate → Configure →
Only select repositories → hephaestus). Первый PR — «Configure Renovate»/Dependency Dashboard (issue); дальше PR по
понедельникам, не больше 5 открытых, мерджит человек.
