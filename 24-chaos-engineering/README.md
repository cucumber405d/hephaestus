# 24-chaos-engineering — устойчивость, проверенная Chaos Mesh

Сервисы 08 (Inventory с тремя механизмами устойчивости — Resilience4j, Spring Cloud Circuit Breaker, Spring 7 —
Supplier, Redis как запасной кэш, Postgres) на kind. Сбои вносит **Chaos Mesh**: каждый эксперимент — ресурс в git, его
гипотеза — проверка скрипта (ok/FAIL), после него сбой убирается и проверяется восстановление.

| | Сбой | Итог |
|---|---|---|
| E1 | задержка пакетов Supplier 1,5 с (NetworkChaos) | гипотеза 08 держится: кэш, spring платит ретраями, breaker'ы отвечают сразу |
| E2 | Supplier лежит (PodChaos pod-failure) | держится |
| E3 | Supplier отвечает 503 (HTTPChaos, без кода сбоев) | держится: spring 36 вызовов на 12 запросов, breaker'ы 9 |
| E4 | Redis убит (PodChaos pod-kill) | держится; после рестарта записи в кэш теряются, пока клиент не переподключится |
| E5 | CPU Inventory (StressChaos) | ответы верны, хвост задержек растёт |
| E6 | DNS Supplier (DNSChaos) | **не внедряется** в read-only root filesystem — защиту не ослабляли |
| E7 | часы Inventory на час назад (TimeChaos) | длительности те же, отметки времени врут |
| W | медленный Supplier → убитый Redis → Supplier лежит (Workflow + StatusCheck) | **находка**: breaker открыт + кэш потерян = 503, сценарий прерван |

- Запуск: [docs/start.md](docs/start.md)
- Как устроено: [docs/architecture.md](docs/architecture.md)
- Цифры и уроки: [docs/learning-notes.md](docs/learning-notes.md)
- Решение: [ADR-0034](../docs/adr/0034-chaos-mesh.md)
- Дизайн и план: [specs](docs/superpowers/specs/2026-12-11-24-chaos-engineering-design.md),
  [plans](docs/superpowers/plans/2026-12-11-24-chaos-engineering.md)
