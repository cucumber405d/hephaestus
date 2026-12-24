# 30-polyglot-persistence — какое хранилище под какую задачу

Кузница продаёт изделия через интернет. Карточки лежат в PostgreSQL, корзина — в Valkey, поиск — в OpenSearch, который
следует за каталогом через Debezium и Kafka. Два поединка отвечают, когда вместо PostgreSQL нужно что-то другое.

| Поединок, 100 000 изделий | PostgreSQL, p95 | Соперник, p95 | Вердикт |
|---|---|---|---|
| Карточки: JSONB против MongoDB | 3,4 мс | 5,0 мс | PostgreSQL достаточно |
| Поиск: `tsvector` + `pg_trgm` против OpenSearch | 92 мс | 6,9 мс | OpenSearch быстрее в 13 раз |

Правило записано до замеров: отдельное хранилище побеждает, если умеет нужное, чего PostgreSQL не умеет без сторонних
расширений, или если его p95 лучше не менее чем в 3 раза.

- Запуск: [docs/start.md](docs/start.md)
- Как устроено: [docs/architecture.md](docs/architecture.md)
- Замеры, настройки и уроки: [docs/learning-notes.md](docs/learning-notes.md)
- Решения: [ADR-0042](../docs/adr/0042-storage-per-task.md), [ADR-0043](../docs/adr/0043-search-as-cdc-projection.md)
- Глава учебника: 2.6.8 «Какое хранилище выбрать»
- Дизайн и план: [specs](docs/superpowers/specs/2026-12-23-30-polyglot-persistence-design.md),
  [plans](docs/superpowers/plans/2026-12-23-30-polyglot-persistence.md)
