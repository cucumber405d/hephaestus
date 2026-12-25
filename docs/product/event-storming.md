# Event Storming мастерской

Одна сессия на бумаге для двух путей заказа. События названы так, как они называются в коде, и для каждого указано место,
поэтому лист можно проверить.

Цвета как на стене: **оранжевый** — событие, **синий** — команда, **лиловый** — правило («когда случилось, сделай»),
**розовый** — внешняя система, **красный** — вопрос.

## Покупка со склада

```mermaid
flowchart LR
    classDef event fill:#ffb347,stroke:#b36b00,color:#000
    classDef command fill:#9ec9ff,stroke:#2b6cb0,color:#000
    classDef policy fill:#d9b3ff,stroke:#6b2fa0,color:#000

    place["Разместить заказ"]:::command --> placed["OrderPlaced"]:::event
    placed --> p1{{"заказ размещён → зарезервировать деньги"}}:::policy --> paid["PaymentReserved"]:::event
    p1 --> declined["PaymentDeclined"]:::event
    paid --> p2{{"деньги есть → зарезервировать изделие"}}:::policy --> stock["StockReserved"]:::event
    p2 --> nostock["StockUnavailable"]:::event
    stock --> p3{{"изделие есть → назначить доставку"}}:::policy --> sent["DeliveryScheduled"]:::event
    p3 --> nodelivery["DeliveryFailed"]:::event
    nostock --> back1{{"изделия нет → вернуть деньги"}}:::policy --> refunded["PaymentRefunded"]:::event
    nodelivery --> back2{{"доставки нет → снять резерв, вернуть деньги"}}:::policy --> released["StockReleased"]:::event
    back2 --> refunded
```

Все события — в [10](../../10-outbox-saga/docs/architecture.md). Правила там исполняют двумя способами: каждый сервис сам
(хореография) или один ведущий (оркестрация). На стикерах этой разницы нет, и это хорошо: способ — решение инженеров, а
правило — решение мастерской.

## Изготовление на заказ

```mermaid
flowchart LR
    classDef event fill:#ffb347,stroke:#b36b00,color:#000
    classDef command fill:#9ec9ff,stroke:#2b6cb0,color:#000
    classDef policy fill:#d9b3ff,stroke:#6b2fa0,color:#000
    classDef external fill:#ffc0cb,stroke:#b03060,color:#000

    quote["Узнать цену и срок"]:::command --> accept["Принять заказ"]:::command
    accept --> requested["WorkOrderRequested"]:::event
    requested --> p1{{"наряд запрошен → проверить материал"}}:::policy
    p1 --> supplier[["Поставщик"]]:::external
    p1 --> failed["WorkOrderFailed"]:::event
    p1 --> start["Кузнец берёт наряд"]:::command --> started["WorkOrderStarted"]:::event
    started --> done["Кузнец завершает"]:::command --> completed["WorkOrderCompleted"]:::event
```

События — в [13](../../13-modular-monolith/README.md) и [16](../../16-cqrs-event-sourcing/README.md).

## Где проступили границы

| Граница | Что на неё указывает |
|---|---|
| **Payment** | слово «резерв» значит деньги, а не изделие |
| **Inventory** | то же слово «резерв» значит изделие |
| **Delivery** | заказ здесь — адрес и посылка, цена никому не нужна |
| **Forge** | появляются другие люди (кузнец) и другое время: дни, а не секунды |
| **Поставщик** | не наш, говорит на своём языке и иногда молчит |

## Красные стикеры

<!-- tag::questions[] -->
1. **Когда деньги списаны?** Событие называется `PaymentReserved`, а события «деньги списаны» нет ни на листе, ни в коде.
   Для учебного платежа это неважно, для настоящего магазина — первый вопрос.
2. **Кто сообщает покупателю об отказе?** Уведомления есть в [09](../../09-events-kafka/README.md), но к саге из 10 они не
   подключены.
3. **Что, если кузнец заболел после `WorkOrderStarted`?** Наряд остаётся начатым навсегда: правила для этого нет.
<!-- end::questions[] -->

Ни один из трёх вопросов не виден по коду отдельного подпроекта. Их показал лист, на котором события лежат подряд.
