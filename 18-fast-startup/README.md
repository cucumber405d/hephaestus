# 18-fast-startup — откуда берётся быстрый старт Java-сервиса

REST-каталог из 02 (JPA/Hibernate, Flyway, MapStruct, springdoc, ETag, merge-patch, PostgreSQL) в **четырёх
вариантах запуска из одного кода**: обычная JVM 25, JVM с **AOT cache** (Project Leyden, JEP 483/514/515), Spring
AOT + AOT cache, **GraalVM native image**. Плюс `aot-trained` — кэш, обученный под нагрузкой. Всё измерено на одном
коммите: старт, память, прогрев, пропускная способность, GC и — главное — сколько ждёт новый под при
масштабировании в Kubernetes.

| | jvm | aot | aot-spring | native |
|---|---|---|---|---|
| Spring «Started in» | 3,56 с | 1,65 с | 1,19 с | 0,24 с |
| RSS после старта | 247 МиБ | 219 МиБ | 215 МиБ | 85 МиБ (55 в лимите 128) |
| req/s после прогрева | 7903 | 7738 | 7878 | 3911 |
| новый под на kind до Ready | 9 с | 5–7 с | 4 с | 3 с |
| сборка образа | 23 с | 55 с | 62 с | 137 с (пик 13,6 ГБ RAM) |

Цифры, разбор «почему так», ловушки native и GC — в [learning-notes](docs/learning-notes.md).

| Что | Где |
|---|---|
| Варианты образов, тренировка кэша против PostgreSQL | `docker/*.Dockerfile`, `scripts/build-images.sh`, [ADR-0023](../docs/adr/0023-images-by-dockerfile-with-training.md) |
| Подсказки для native (что пришлось объявить) | `NativeHints`, `NativeHintsTest` |
| Одинаковый API-smoke для всех вариантов | `scripts/e2e.sh` |
| Замеры, GC, JFR | `scripts/bench.sh`, `scripts/gc.sh`, `scripts/jfr.sh` |
| Масштабирование на kind | `k8s/`, `scripts/scale-drill.sh` |
| Какой путь по умолчанию | [ADR-0024](../docs/adr/0024-default-startup-path.md) |

**Документы:** [start](docs/start.md) — команды; [architecture](docs/architecture.md) — что кэширует каждый
вариант и как собираются образы; [learning-notes](docs/learning-notes.md) — таблицы и выводы.
