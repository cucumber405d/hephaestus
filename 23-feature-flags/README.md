# 23-feature-flags — включить поведение, не выкатывая код

Сервисы 06 (Spring Cloud Gateway → Ordering → Inventory) с флагами **OpenFeature** в Ordering, флаги отдаёт
**flagd** (провайдер in-process), определения — файл в git:

| Флаг | Вид | Что делает |
|---|---|---|
| `order-stock-precheck` | release toggle | перед резервом проверить остатки и назвать все недостающие SKU (409 `skus`); включается по доле клиентов |
| `order-intake` | ops kill switch | закрыть приём заказов: 503 `intake-paused`, `Retry-After: 5`; чтение работает |
| `max-order-lines` | permission | лимит строк в заказе: 20 для retail, 50 для `X-Customer-Segment: wholesale` (жёсткий потолок 50) |

Главное из прогона: правка ConfigMap доходит до Ordering за 64–97 с (задержка kubelet), поэтапное включение липкое
по клиенту, без flagd in-process работает на последнем наборе флагов, а RPC — на значениях по умолчанию с ~2 с на
заказ. Подробно — [learning-notes](docs/learning-notes.md).

- Запуск: [docs/start.md](docs/start.md)
- Как устроено: [docs/architecture.md](docs/architecture.md)
- Цифры и уроки: [docs/learning-notes.md](docs/learning-notes.md)
- Решение: [ADR-0033](../docs/adr/0033-feature-flags-openfeature-flagd.md)
- Дизайн и план: [specs](docs/superpowers/specs/2026-12-10-23-feature-flags-design.md),
  [plans](docs/superpowers/plans/2026-12-10-23-feature-flags.md)
