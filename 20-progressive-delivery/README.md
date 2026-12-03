# 20-progressive-delivery — релиз, который откатывается сам

Сервисы 19 (Gateway → Ordering → Inventory) под Istio Ambient, но выпускаются **Argo Rollouts**: новая версия
Inventory получает 10 → 30 → 60 % трафика через веса **Gateway API** (их исполняет waypoint), и после каждого шага
**анализ в Prometheus** по метрикам waypoint решает, идти дальше или откатиться. Ordering — **blue-green** с
Job-проверкой preview. Поверх — **SLO как код** (Sloth) с multi-window multi-burn-rate алертами через
**Alertmanager** и **Skaffold** для внутреннего цикла. Кода своего нет: те же образы 19, другой способ выпуска.

| Что показано | Как проверено |
|---|---|
| Canary на весах HTTPRoute с анализом 5xx / p99 / числа запросов («нет данных» = провал) | e2e: веса 10/30/60, анализы успешны, v2 стабилен |
| Плохой релиз откатывается сам | 30 % 503 на canary → откат через 181 с, маршрут снова 100 % stable |
| Blue-green с проверкой до переключения | Job читает через `ordering-preview`, active переключается после успеха |
| SLO 99,5 % и burn-rate алерты из исходника | правила Sloth сверяются в CI; page-алерт приходит вебхуком и снимается |
| Внутренний цикл | Skaffold: изменение → ответ нового пода за 56 с |

Главные выводы (цифры — в [learning-notes](docs/learning-notes.md), n=1 с ноутбука):
- **Радиус поражения:** за 181 с до отката плохая версия дала 3,0 % ошибок Inventory против 29,2 % при тех же сбоях на
  всех подах — 10,4 % от «выкатили сразу всем», ровно вес canary (10 %).
- **Цена:** хороший релиз идёт 567 с (три паузы по 3 мин: минута прогрева JVM + 2 мин окна анализа) вместо секунд у
  RollingUpdate; анализу нужен трафик — тихий сервис без нагрузки откатится по «нет данных».
- **Холодный JVM — ложная тревога:** с паузой 2 мин окно ловило первые медленные запросы нового пода, и хороший
  релиз прерывался по p99 (555 мс, 0 ошибок). Анализ должен смотреть мимо прогрева.
- **Burn rate вместо порога:** 30 % 503 на всех подах — page через 42–93 с, resolved через ≈ 3 мин после
  устранения; 3 % ошибок от плохого canary бюджет почти не трогают.

| Что | Где |
|---|---|
| Rollouts, Services, маршрут canary | `k8s/app/`, `k8s/mesh/route/inventory.yaml` |
| Анализы, PodMonitor, алерты, alert-sink | `k8s/observability/` |
| SLO как код | `slo/`, `scripts/gen-slo.sh` → `k8s/observability/prometheusrule-slo.yaml` |
| Платформа: Prometheus, Alertmanager, Argo Rollouts | `platform/apps/templates/{monitoring,argo-rollouts,progressive-delivery}.yaml`, профиль `delivery` |
| Проверки и сценарии | `scripts/e2e.sh`, `scripts/drill.sh`, `scripts/test/` |
| Внутренний цикл | `skaffold.yaml`, `k8s/overlays/dev`, `scripts/inner-loop.sh` |
| Решения | [ADR-0027](../docs/adr/0027-progressive-delivery-argo-rollouts.md), [ADR-0028](../docs/adr/0028-slo-as-code-burn-rate.md) |

**Документы:** [start](docs/start.md) — команды; [architecture](docs/architecture.md) — как устроено;
[learning-notes](docs/learning-notes.md) — числа и выводы.
