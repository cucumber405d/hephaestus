# 19-service-mesh — что mesh берёт на себя вместо приложения

Сервисы 06 (Spring Cloud Gateway → Ordering → Inventory) в **Istio Ambient** — без sidecar: ztunnel на каждом узле
(L4, mTLS по HBONE) и waypoint на namespace (L7). Один и тот же сбой Inventory гасится то **Resilience4j** в
Ordering, то **ретраями, таймаутом и outlier detection waypoint**, то обоими, то никем — и всё измерено.

| Что показано | Как проверено |
|---|---|
| mTLS без единой строки кода, STRICT с «краем» (вход и PostgreSQL принимают plaintext) | под вне mesh получает обрыв от Ordering и 200 от края; без STRICT — 200 и от Ordering |
| Доступ на двух уровнях: L7 на waypoint (кто и какой метод), L4 на ztunnel (кто и какой порт) | Gateway читает остатки, но резерв — 403; порт сбоев — только `drill`; обход waypoint — обрыв |
| Переключение трафика v1/v2 на HTTPRoute | 90/10 → 50/50 → 0/100 под нагрузкой без ошибок |
| Mesh против Resilience4j | 6 сценариев, 15 режимов: [learning-notes](docs/learning-notes.md) |

Главные выводы (цифры — в learning-notes, n=1 с ноутбука):
- На кратковременных сбоях ретраи mesh и Resilience4j дают одно и то же (≈2–3 % ошибок вместо 30 %), mesh — без кода.
- **Один больной под:** ретрай в коде не видит подов и каждый раз снова попадает в больной примерно с вероятностью ½
  (14,5 % ошибок, circuit breaker не открывается); outlier detection выбрасывает именно больной под (0 % ошибок,
  18 ретраев).
- **Таймауты:** ретраи HTTPRoute в Istio повторяют только коды ответа, таймаут попытки — нет (24 % ошибок);
  Resilience4j повторяет (1,2 %).
- **Всё лежит:** mesh повторяет каждый отказ (3 попытки на запрос); два повторяющих слоя дают не 9 попыток, а
  очередь и задержку до таймаута; circuit breaker в Ordering снимает нагрузку (0,6 попытки, ответ за 16 мс).

| Что | Где |
|---|---|
| Сбои Inventory по подам, версия, счётчик попыток | `inventory/…/adapter/in/fault`, `InboundLabelsConfiguration` |
| Режим Resilience4j | `ordering/…/ResilientInventoryClient`, `ORDERING_INVENTORY_RESILIENCE=none\|r4j` |
| Mesh: ambient, waypoint, mTLS, политики, маршрут | `k8s/mesh/`, `scripts/route.sh` |
| Istio на платформе | `platform/apps/templates/istio.yaml`, профиль `mesh` |
| Проверки и сценарии | `scripts/e2e.sh`, `scripts/drill.sh` |
| Решения | [ADR-0025](../docs/adr/0025-service-mesh-istio-ambient.md), [ADR-0026](../docs/adr/0026-resilience-mesh-or-code.md) |

**Документы:** [start](docs/start.md) — команды; [architecture](docs/architecture.md) — путь запроса и политики;
[learning-notes](docs/learning-notes.md) — таблицы и выводы.
