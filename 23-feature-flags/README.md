# 23-feature-flags — включить поведение, не выкатывая код

Сервисы 06 (Spring Cloud Gateway → Ordering → Inventory) с флагами **OpenFeature** в Ordering: release toggle,
который включается по доле клиентов, ops-выключатель приёма заказов и число с таргетингом по сегменту. Флаги
отдаёт **flagd** (провайдер in-process), сами флаги — файл в git.

Статус: в работе. Дизайн — [docs/superpowers/specs](docs/superpowers/specs/2026-12-10-23-feature-flags-design.md),
план — [docs/superpowers/plans](docs/superpowers/plans/2026-12-10-23-feature-flags.md).
