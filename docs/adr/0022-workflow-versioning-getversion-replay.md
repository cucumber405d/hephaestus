---
status: accepted
date: 2026-11-30
decision-makers: Dmitry
scope: 17-workflow-orchestration
---

# ADR-0022: Изменение кода workflow — `Workflow.getVersion` и replay-тесты в каждой сборке

## Контекст и проблема

Workflow шага получения живёт 14 дней. Новая логика (второе напоминание посередине) выкатывается, пока тысячи
workflow старой версии ждут на таймерах. Код workflow проигрывается заново по истории; несовпадение команд с
историей — `NonDeterministicException`.

## Рассмотренные варианты

- **`Workflow.getVersion("second-reminder", DEFAULT_VERSION, 1)` + replay записанных историй v1 в CI.**
- Worker versioning (Build IDs): старые workflow доживают на воркерах старой версии.
- Новый тип workflow для новых заказов.

## Решение

Выбраны **`getVersion` и replay-тесты**. Истории трёх сценариев v1 записаны один раз (`HistoryRecorder`,
`src/test/resources/histories`) и проигрываются `WorkflowReplayer` против текущего кода в каждом `verify`.
Для учения 6 из одного исходника собираются три образа (`-Dwf.variant=v1|v2|unsafe`): `unsafe` — то же
изменение без `getVersion`; `ReplayTest.unsafeVariantFailsOnV1History` доказывает, что тест его ловит. Build IDs
— следующий шаг для крупных изменений; здесь хватает одной точки ветвления.

### Последствия

- Хорошо: несовместимое изменение роняет сборку, а не прод; старые workflow идут по старой ветке.
- Плохо: ветки `getVersion` копятся, их чистка требует уверенности, что старых workflow нет; фикстуры надо
  записывать до изменения. Учение 6 показало, что без защиты ошибка проявляется не сразу: изменение молча меняет
  идущие workflow, падает лишь replay историй, уже содержащих события после изменения.
