---
status: accepted
date: 2026-12-03
decision-makers: Dmitry
scope: платформа, 20, релизы сервисов в кластере
---

# ADR-0027: Прогрессивная доставка — Argo Rollouts, canary на весах Gateway API с анализом метрик waypoint

## Контекст и проблема

До 20 новая версия сервиса выкатывалась Deployment (RollingUpdate): готовность пода — единственная проверка, и
плохая версия получает свою долю трафика сразу и до конца выкатки. 19 показал веса на HTTPRoute, но двигал их
скрипт. Вопрос: чем выпускать сервисы так, чтобы плохая версия видела малую долю трафика и откатывалась сама по
метрикам, а не по readiness.

## Движущие факторы

- Решение по **пользовательским** метрикам (5xx, задержка) нового ReplicaSet, а не по пробам пода.
- Работать на том, что уже есть: Argo CD (GitOps), Istio Ambient (waypoint — L7 и метрики), Gateway API.
- Откат без человека; повторяемость (декларативные шаги и анализ в Git).
- Охват для учебника и собеседований: canary, blue-green, анализ, сравнение инструментов.

## Рассмотренные варианты

- Deployment + ручные веса (скрипт 19).
- **Argo Rollouts** + плагин Gateway API (+ AnalysisTemplate на Prometheus).
- Flagger (CRD Canary поверх Deployment, Istio/Gateway API провайдеры).
- Argo Rollouts с маршрутизацией Istio (VirtualService) вместо Gateway API.

## Решение

Выбраны **Argo Rollouts** с плагином `argoproj-labs/gatewayAPI`: canary Inventory двигает веса
`HTTPRoute inventory` (GAMMA, parentRef — Service), после каждого шага (10/30/60 %) — пауза 3 мин (минута прогрева JVM + 2 мин окна) и анализ по
`istio_requests_total` / `istio_request_duration_milliseconds` waypoint для `inventory-canary`; «нет данных» — провал.
Blue-green — для сравнения на Ordering, с Job-проверкой preview перед переключением.

### Последствия

- Хорошо: плохой релиз прерывается без человека (через 181 с после включения ошибок, радиус поражения
  10,4 % — learning-notes 20); радиус поражения ограничен весом canary.
- Хорошо: тот же стандарт (Gateway API), что у входа и mesh; Argo Rollouts — из того же семейства, что Argo CD.
- Плохо: Rollout — свой CRD вместо Deployment (KEDA, HPA, kubectl rollout работают иначе); `kubectl argo rollouts`
  или патчи `status` для abort/promote.
- Плохо: анализ требует трафика; без нагрузки (ночь, тихий сервис) релиз прерывается — нужен синтетический трафик
  или более длинная пауза.
- Плохо: Argo CD и плагин делят одно поле HTTPRoute — обязателен `ignoreDifferences` + `RespectIgnoreDifferences`.

### Подтверждение

`scripts/e2e.sh` (kind на ноутбуке и в CI): веса 10/30/60 видны, три анализа успешны, v3 с 30 % 503 на canary прерван, маршрут
снова 100 % stable; `scripts/drill.sh` 1–3 — время шагов, время до отката, радиус поражения.

## Плюсы и минусы вариантов

### Deployment + ручные веса

- Хорошо: ничего нового в кластере.
- Плохо: решение и откат — человек или самописный скрипт; нет связи с метриками.

### Argo Rollouts + Gateway API

- Хорошо: шаги, паузы, анализ, abort декларативно; переносимо между Gateway API реализациями (Envoy Gateway,
  Istio, Cilium); blue-green в том же CRD.
- Плохо: плагин — отдельный бинарник (init-контейнер), blue-green им не поддерживается.

### Flagger

- Хорошо: остаётся Deployment; встроенные метрики Istio; webhooks нагрузочного теста.
- Плохо: сам создаёт `-primary`/`-canary` объекты (дрейф с Git), меньше контроля над шагами; в платформе уже Argo.

### Argo Rollouts + VirtualService Istio

- Хорошо: зрелая встроенная интеграция без плагина.
- Плохо: API Istio вместо стандарта; в 19 маршрутизация уже на HTTPRoute (ADR-0025).

## Дополнительно

ADR-0025 (Istio Ambient, Gateway API), ADR-0026 (устойчивость в mesh и в коде), ADR-0028 (SLO как код).
Kayenta (статистическое сравнение canary и baseline) — следующий шаг, если простых порогов станет мало.
