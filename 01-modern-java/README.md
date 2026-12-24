# 01-modern-java

Язык и API Java 9–27 на примерах «Мастерской Гефеста». В `features` и `next` — пакет на релиз (`java09` … `java27`),
фича лежит в версии, где стала финальной. Каждая фича — класс + тест; ключевые утверждения доказаны тестами.

- `features/` — Java 25, все финальные фичи 9–25
- `patterns/` — Java 25, 31 паттерн (GoF, интеграция сообщений, конкурентность, представление и другие) на домене
  мастерской, 26 пакетов, без фреймворков ([ADR-0044](../docs/adr/0044-classic-patterns-in-01.md))
- `next/` — Java 27 + `--enable-preview`: финальное из 26 и превью 27

Документация: [docs/start.md](docs/start.md), [docs/architecture.md](docs/architecture.md),
[docs/learning-notes.md](docs/learning-notes.md). Спека и план — [docs/superpowers/](docs/superpowers/).
