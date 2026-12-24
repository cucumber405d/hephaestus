# 30 — запуск

Нужны JDK 25, Docker, curl, python3. Команды — из корня репозитория, в Git Bash.

## Тесты

```bash
./mvnw -f 30-polyglot-persistence/pom.xml verify      # ~3 мин; хранилища поднимает Testcontainers
```

## Стенд

```bash
30-polyglot-persistence/scripts/stack-up.sh           # сборка образов и все сервисы, ~2–3 мин
30-polyglot-persistence/scripts/stack-up.sh cards     # только PostgreSQL и MongoDB; ещё есть basket и search
docker compose -p hephaestus-30 down -v               # убрать вместе с данными
```

| Порт | Что |
|---|---|
| 18300 | каталог на PostgreSQL: `/api/items`, `/api/items/search?q=` |
| 18301 | корзина: `/api/baskets/{id}` |
| 18302 | поиск: `/api/search?q=`, перестроение `POST /api/search/rebuild`, его ход — `GET` туда же |
| 18303 | Kafka Connect |
| 18304 | тот же каталог на MongoDB; поиска по тексту у него нет (501) |
| 18305 | OpenSearch |

```bash
curl -s localhost:18300/api/items -H 'Content-Type: application/json' -d '{"name":"Schmiedehammer","category":"TOOLS","price":{"amount":"45","currency":"EUR"},"attributes":{"handleWood":"Esche"}}'
curl -s 'localhost:18302/api/search?q=Hammer'         # через секунду-другую
```

Каждый успешный ответ несёт заголовок `X-Store-Time-Us` — сколько микросекунд заняло само хранилище.

## Проверки

```bash
30-polyglot-persistence/scripts/e2e.sh                # свой стенд, ~4 мин
28-bdd-e2e/scripts/run.sh 30-polyglot-persistence     # сценарии Gherkin на работающем стенде, ~1 мин
30-polyglot-persistence/scripts/drills.sh all         # четыре сбоя, ~4–5 мин; можно по одному: 1, 2, 3, 4
```

## Поединки

```bash
30-polyglot-persistence/scripts/duel.sh cards         # 100 000 изделий, ~10 мин
30-polyglot-persistence/scripts/duel.sh search        # ~10 мин
30-polyglot-persistence/scripts/duel.sh search 5000   # другой объём — другой победитель
```

Отчёт — в `30-polyglot-persistence/target/duel-<имя>/report.md`. Для чисел, которые собираетесь записать, остановите
кластер kind и всё тяжёлое. `RUNS`, `VUS`, `WARMUP`, `MEASURE` меняют условия.

`scripts/load.sh <count>` заполняет работающий стенд теми же данными. **Прежние изделия он удаляет.**

## Если что-то не так

- **Поиск отвечает 503.** Первые секунды после старта индекса ещё нет. Если не проходит — `docker compose -p
  hephaestus-30 logs search`: проекция пишет в журнал, на какой записи она стоит и почему.
- **Проекция стояла больше суток.** Топик хранит отметки об удалении 24 часа. После долгой остановки перестройте индекс
  (`POST /api/search/rebuild`), иначе удалённые изделия могут остаться в поиске.
- **Изделие не находится.** `curl -s localhost:18302/api/search/rebuild` показывает отставание (`lag`). Состояние
  коннектора: `curl -s localhost:18303/connectors?expand=status`.
- **Сборка образов падает с 401.** Устарел вход в Docker Hub: `docker login`. `stack-up.sh` берёт базовый образ у
  Docker, поэтому обычно хватает и просто `docker pull`.
