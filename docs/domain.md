# Домен «Мастерская Гефеста»

Мастерская продаёт изделия со склада и куёт на заказ. Код и термины — английский, документация — русский.

| Контекст | Ответственность | Ключевые понятия | Подпроекты |
|---|---|---|---|
| Catalog | Изделия, цены, поиск | `Item`, `Price`, `Category`, `Attributes` | 02–04, 30 |
| Basket | Корзина до заказа, живёт 30 минут | `Basket`, `QuantityChange` | 30 |
| Ordering | Жизненный цикл заказа | `Order`, `OrderLine`, `OrderStatus` | 06, 09, 10, 16 |
| Inventory | Остатки, резервирование | `StockItem`, `Reservation` | 06, 08, 10 |
| Forge | Изготовление на заказ | `WorkOrder`, `Material`, `Smith` | 01, 13–16 |
| Payment | Оплата, возвраты (fake-провайдер) | `Payment`, `Refund` | 10, 17 |
| Delivery | Отправка | `Shipment`, `Courier` | 10 |
| Notification | Уведомления | `Notification`, `Channel` | 09 |
| Customer | Профиль клиента (auth — Keycloak) | `Customer` | 07 |
| Supplier (внешний) | Нестабильный поставщик материалов | — | 01, 08, 13–15 |

**Карта контекстов**
- Catalog → Ordering: upstream / conformist.
- Ordering — центр саги. Хореография: `OrderPlaced` → Payment → `PaymentReserved` → Inventory → `StockReserved` → Delivery → `DeliveryScheduled`. Оркестрация (10): сага `Sagas` в Ordering.
- Supplier → Inventory/Forge через Anti-Corruption Layer.
- Роли Keycloak: `customer`, `smith`, `admin`.

**Доменные события** (так они называются в коде; полный лист — [product/event-storming.md](product/event-storming.md)):

- Ordering: `OrderPlaced`
- Payment: `PaymentReserved`, `PaymentDeclined`, `PaymentRefunded`
- Inventory: `StockReserved`, `StockUnavailable`, `StockReleased`
- Delivery: `DeliveryScheduled`, `DeliveryFailed`, `DeliveryCancelled`
- Forge: `WorkOrderRequested`, `WorkOrderStarted`, `WorkOrderCompleted`, `WorkOrderFailed`

Подпроект берёт нужный срез и может упрощать модель под свою тему.
