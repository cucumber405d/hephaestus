# 31-ai-advisor — ИИ-помощник, на которого можно положиться

Помощник мастерской отвечает по справочнику кузнеца и каталогу. Модель работает локально через Ollama, а источники, права,
лимиты и качество проверяет код. Купить модель не может: она предлагает, а подтверждает человек.

На 40 размеченных вопросах лучшая модель (`gemma4:12b`) верно ответила на 36, ни одна из 7 атак не удалась; как это
измерено и что осталось — [eval-results.md](docs/eval-results.md).

```bash
./mvnw -f 31-ai-advisor/pom.xml verify       # тесты, модель не нужна
31-ai-advisor/scripts/e2e.sh                 # стенд с заглушкой вместо модели
31-ai-advisor/scripts/drills.sh all          # четыре сбоя
31-ai-advisor/scripts/eval.sh all            # оценка настоящих моделей, нужны Ollama и видеокарта
```

- Запуск и порты: [start.md](docs/start.md)
- Устройство: [architecture.md](docs/architecture.md)
- Настройки и уроки: [learning-notes.md](docs/learning-notes.md)
- Решения: [ADR-0046](../docs/adr/0046-model-proposes-human-confirms.md),
  [ADR-0047](../docs/adr/0047-judge-the-model-by-code.md)
- Дизайн и план: [specs](docs/superpowers/specs/2026-12-24-31-ai-advisor-design.md),
  [plans](docs/superpowers/plans/2026-12-24-31-ai-advisor.md)
