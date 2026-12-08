# 22 follow-ups и 429 — короткий дизайн

Дата: 2026-12-08. Одобрено Dmitry («ok»). Решения агента, кроме отмеченных.

## Зачем

Закрыть отложенные мелочи финального ревью 22 (PR #46) и причину падений CI на `HTTP 429` от Maven Central
(11-observability на PR #46: «No plugin found for prefix 'jib'»).

## Находка по 429

Кеш `~/.m2` сохраняет только job сборки (`verify`); Jib вызывается в другом job (images/e2e), который кеш только
читает — плагин и его зависимости никогда не попадают в кеш и качаются из Central в каждом прогоне. PR с корневым
`pom.xml` запускает ~16 workflow сразу; повторы (`.mvn/maven.config`, 5 × 10 с) не спасают. Полные координаты Jib
(ночное предложение) не помогли бы: плагин всё равно качается.

## Что делаем

1. **429:** в каждом job, сохраняющем кеш (`build-subproject.yml`, встроенные в 12, 14–18, 22), к `verify` добавить
   `dependency:resolve-plugins` — плагины всех модулей (Jib и др.) попадают в кеш.
2. **Renovate:** образ `sonarqube` — одна группа для workflow и Compose; версия `renovate` для валидатора закреплена
   в workflow 22 с комментарием `# renovate:` (regex-manager для `.github/workflows/22-quality-gates.yml`).
3. **Охрана POM:** workflow `pom-guard` на `**/pom.xml` запускает только `pom-check.sh` (секунды); workflow 22 на
   любой POM не запускается (~15 мин).
4. **Профиль `quality`:** PIT по умолчанию выключен (`quality.pit.skip=true`, 02 — `false`), `failWhenNoMutations`
   = false; `-XepExcludedPaths` покрывает и `generated-test-sources`; JSpecify — прямой зависимостью в 02/catalog,
   из профиля убрана (профиль не меняет scope); `pom_modules_check` предупреждает о процессорах аннотаций в
   зависимостях модуля (Lombok, `spring-boot-configuration-processor`, `hibernate-jpamodelgen`) — под профилем их
   не видно (явный `annotationProcessorPaths` отключает поиск на classpath).
5. **`gate.sh`:** проверка «Error Prone не стартовал» — по `IllegalAccessError|An unhandled exception was thrown by
   the Error Prone`, не по слову `exception` (ловило ссылки `errorprone.info/bugpattern/...Exception`).
6. **PIT 97/99:** два прогона подряд на одном коде, сравнить `mutations.xml`; по причине — тест или исключение.
7. `docs/textbook/questions.md`: «Сам ли Renovate делает PR?».

## Не цели

Исправлять находки отчёта в других подпроектах; полные координаты Jib; зеркало Maven Central.

## Проверка

Фикстуры и `pom-check` (в т.ч. новые проверки — красные до правки); `renovate-config-validator`; строгий 02 зелёный,
PIT дважды одинаково; `verify -Pquality` в подпроекте без PIT-свойств — PIT пропущен; CI PR зелёный, в логах e2e/
images Jib — из кеша (нет `Downloading … jib-maven-plugin`) со второго прогона.
