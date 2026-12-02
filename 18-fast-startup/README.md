# 18-fast-startup — откуда берётся быстрый старт Java-сервиса

REST-каталог из 02 (JPA/Hibernate, Flyway, MapStruct, springdoc, ETag, merge-patch, PostgreSQL) в **четырёх
вариантах запуска из одного кода**: обычная JVM 25, JVM с **AOT cache** (Project Leyden, JEP 483/514/515), Spring
AOT + AOT cache, **GraalVM native image**. Плюс `aot-trained` — кэш, обученный под нагрузкой. Всё измерено на одном
коммите: старт, память, прогрев, пропускная способность, GC и — главное — сколько ждёт новый под при
масштабировании в Kubernetes.

| | jvm | aot | aot-spring | native |
|---|---|---|---|---|
| готов, от `docker run` (медиана 5) | 4,79 с | 2,91 с | 2,79 с | 1,28 с |
| Spring «Started in» | 3,44 с | 1,53 с | 1,19 с | 0,24 с |
| память после старта / под нагрузкой | 247 / 388 МиБ | 228 / 361 МиБ | 209 / 339 МиБ | 85 / 68 МиБ (52 в лимите 128) |
| req/s после прогрева | 8018 | 7902 | 8032 | 3880 |
| новый под на kind до Ready | 8–9 с | 5 с | 4–5 с | 2–3 с |
| сборка образа | 23 с | 55 с | 62 с | 137 с (пик 13,6 ГБ RAM) |

Ноутбук, 2 CPU / 512 МиБ без swap. Старт — медиана 5 холодных стартов; всё под нагрузкой — один прогон (n=1,
разброс между прогонами ±5 %). «Started in» и «готов» отличаются в разы: во втором — создание контейнера, запуск
JVM и пробы, именно его ждут балансировщик и автоскейлер.

Цифры, разбор «почему так», ловушки native и GC — в [learning-notes](docs/learning-notes.md).

| Что | Где |
|---|---|
| Варианты образов, тренировка кэша против PostgreSQL | `docker/*.Dockerfile`, `scripts/build-images.sh`, [ADR-0023](../docs/adr/0023-images-by-dockerfile-with-training.md) |
| Подсказки для native (что пришлось объявить) | `NativeHints`, `NativeHintsTest` |
| Одинаковый API-smoke для всех вариантов | `scripts/e2e.sh` |
| Замеры, GC, JFR, память | `scripts/bench.sh`, `scripts/gc.sh`, `scripts/jfr.sh`, `scripts/memory-probe.sh` |
| Масштабирование на kind | `k8s/`, `scripts/scale-drill.sh` |
| Какой путь по умолчанию | [ADR-0024](../docs/adr/0024-default-startup-path.md) |

**Документы:** [start](docs/start.md) — команды; [architecture](docs/architecture.md) — что кэширует каждый
вариант и как собираются образы; [learning-notes](docs/learning-notes.md) — таблицы и выводы.
