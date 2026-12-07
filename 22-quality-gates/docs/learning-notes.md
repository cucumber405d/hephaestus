# 22 — Quality gates: заметки и цифры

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
