# 22-quality-gates — проверки, которые валят сборку, и что они находят в монорепо

У 22 нет своего домена: его предмет — качество чужого кода. Профиль **`quality`** корневого POM подключает к javac
**Error Prone + NullAway** (null-безопасность по аннотациям **JSpecify**) и мутационное тестирование **PIT**; обычная
сборка не меняется. На **02-rest-service** проверки строгие — находка или слабые тесты валят сборку; по остальным
подпроектам — отчёт. **SonarQube Community** (свой, в Compose и сервисным контейнером в CI) анализирует 02 и валит job
по красному quality gate. **Renovate** (GitHub App) раз в неделю предлагает обновления — без автомержа.

| Что показано | Как проверено |
|---|---|
| Строгий 02: Error Prone и NullAway как ошибки | подложенное разыменование `@Nullable` → компиляция падает; в 02 — 0 находок |
| PIT с порогом 95 % | 99 % (74/75) после граничных тестов; порог 100 → «Mutation score of 99 is below threshold of 100» |
| Отчёт по монорепо | 16 подпроектов собираются с профилем; 219 находок NullAway, 63 Error Prone, 0 сломанных сборок |
| Quality gate SonarQube | покрытие 90,4 % при пороге 90 — зелёный; порог 99 → «coverage = 90.4 (fails when LT 99)», exit 1 |
| CI | workflow 22: фикстуры и `renovate-config-validator`, строгий 02, SonarQube — зелёные |

Главные выводы (цифры — в [learning-notes](docs/learning-notes.md)):
- **NullAway делает null-контракт видимым, но не видит сквозь сгенерированный код**: 29 находок в 02 — «здесь может
  быть null, а тип говорит, что нет»; настоящих NPE среди них не оказалось (защита уже стояла в конструкторах и
  парсере PATCH — её держали проверки в рантайме, теперь её видит и компилятор). Геттеры DTO из OpenAPI NullAway
  считает не-null — граница, через которую null входит в сервис, остаётся на совести кода и тестов.
- **Покрытие строк ≠ проверенное поведение**: PIT на 92 % покрытия оставил выживших на границах (`<` вместо `<=`) —
  тесты проходили по строке, не проверяя предел.
- **Проверка, которую не опрашивают, ничего не проверяет**: скрипт ждёт анализ на сервере и читает статус gate;
  каждую проверку доказывали подложенным провалом.

| Что | Где |
|---|---|
| Профиль `quality` | `../pom.xml` (profiles), `../02-rest-service/pom.xml` (строгие свойства), `../01-modern-java/next/pom.xml` |
| Отчёт по монорепо | `scripts/report.sh`, `scripts/report.py` |
| SonarQube | `compose.yaml`, `sonar/quality-gate.json`, `scripts/sonar.sh`, `scripts/sonar_gate.py` |
| Renovate | `../renovate.json`, `# renovate:` в `../platform/apps/values.yaml` |
| Проверки | `scripts/gate.sh`, `scripts/test/`, `../.github/workflows/22-quality-gates.yml` |
| Лицензии зависимостей | `licences/licences.sh`, `licences/policy.json`, `licences/exceptions.json` |
| Решения | [ADR-0031](../docs/adr/0031-quality-gates.md), [ADR-0032](../docs/adr/0032-renovate.md), [ADR-0048](../docs/adr/0048-licence-allow-list.md) |

**Документы:** [start](docs/start.md) — команды; [architecture](docs/architecture.md) — как устроено;
[learning-notes](docs/learning-notes.md) — числа, ловушки, выводы.
