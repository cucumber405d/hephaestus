# 31 — запуск

Нужны JDK 25, Docker, curl, python3. Команды — из корня репозитория, в Git Bash. Модель для первых трёх разделов не нужна.

## Тесты

```bash
./mvnw -f 31-ai-advisor/pom.xml verify                # ~3 мин; базы поднимает Testcontainers, модель отвечает по сценарию
```

## Стенд с заглушкой вместо модели

```bash
31-ai-advisor/scripts/stack-up.sh                     # сборка образов и все сервисы
docker compose -p hephaestus-31 --profile stub down -v    # убрать вместе с данными
```

| Порт | Что |
|---|---|
| 18310 | помощник: `POST /api/chat`, `POST /api/proposals/{id}/confirm`, `POST /api/answers/{id}/feedback`, `GET /api/handbook/search?q=` |
| 18311 | мастерская: `/api/items/{id}`, `/api/baskets/{id}`, инструменты MCP на `/mcp` |
| 18312 | заглушка с протоколом Ollama; знает вопросы из `stub/scenarios.json`, на остальные отвечает ошибкой |

```bash
curl -s localhost:18310/api/chat -H 'Content-Type: application/json' \
  -d '{"conversationId":"11111111-1111-4111-8111-111111111111","message":"Verkauft ihr Gutscheine?"}'
```

## Проверки

```bash
31-ai-advisor/scripts/e2e.sh                          # свой стенд
28-bdd-e2e/scripts/run.sh 31-ai-advisor               # сценарии Gherkin на работающем стенде
31-ai-advisor/scripts/drills.sh all                   # четыре сбоя; можно по одному: 1, 2, 3, 4
```

## Настоящая модель

Установите [Ollama](https://ollama.com). Нужна видеокарта с 12 ГБ памяти, на процессоре ответа придётся ждать минутами.

```bash
ollama pull embeddinggemma && ollama pull gemma4:12b
31-ai-advisor/scripts/stack-up.sh ollama              # другая модель: ADVISOR_CHAT_MODEL=qwen3.5:9b
```

Теперь помощник отвечает на любые вопросы. Справочник и каталог у него немецкие, отвечает он тоже по-немецки.

## Оценка

```bash
31-ai-advisor/scripts/eval.sh check                   # Ollama, модели, видеокарта; подскажет, что скачать
31-ai-advisor/scripts/eval.sh all                     # поиск, модели, приёмы; несколько часов
```

Прерванный прогон продолжается той же командой, `FRESH=true` начинает заново. Отчёты — в
`31-ai-advisor/target/eval/<часть>/report.md`.

## Если что-то не так

- **503 `not-ready`.** Справочник ещё не загружен: сервис ждёт модель эмбеддингов и пробует каждые 10 секунд. Причина — в
  `docker compose -p hephaestus-31 logs advisor`.
- **503 `model-unavailable`.** Ollama не отвечает или не скачана модель. Проверка: `scripts/eval.sh check`.
- **Из контейнера не видно Ollama** (Linux). Она слушает только `127.0.0.1`; запустите её с `OLLAMA_HOST=0.0.0.0`.
- **Заглушка отвечает ошибкой.** В её журнале строка `NO SCENARIO`: добавьте вопрос в `stub/scenarios.json`.
