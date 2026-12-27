# 20 — запуск

## Что нужно

JDK 25, Docker, kind, kubectl, helm (для bootstrap платформы), curl, python3 с PyYAML; для внутреннего цикла —
Skaffold v2. Плагин `kubectl argo rollouts` не нужен: скрипты читают и двигают Rollout через `kubectl`
(`promote --full` — это патч `status.promoteFull`). Самый лёгкий профиль — `delivery` (вход, CNPG, Istio,
Prometheus + Alertmanager, Argo Rollouts), он же в CI.

## На kind

```bash
platform/bootstrap.sh delivery <git-ревизия>          # или full: всё, включая monitoring и argoRollouts
20-progressive-delivery/scripts/deploy-local.sh        # образы 19 (Jib) в kind, mesh, Rollouts, наблюдаемость
20-progressive-delivery/scripts/e2e.sh                 # ~45 минут; E2E_ALERT=false — без проверки алерта (~35)
curl -H 'Host: delivery.localtest.me' -H 'API-Version: 2' http://127.0.0.1/api/stock/ANVIL-01
```

Ревизия должна быть на GitHub: Argo CD читает репозиторий, а не рабочую копию. В профиле `full` 20 разворачивает
Argo CD (приложение `progressive-delivery`, образы `sha-fed4fcf` из GHCR, веса HTTPRoute он не трогает); в профиле
`delivery` оно выключено, и учения разворачивает `deploy-local.sh` — иначе selfHeal возвращал бы шаблоны Rollout,
которые меняют учения.

## Релиз руками

```bash
NS=hephaestus-20
# новый релиз Inventory: другой шаблон пода -> canary 10 -> 30 -> 60 -> 100 % с анализом после каждого шага
kubectl -n $NS patch rollout inventory --type=json \
  -p '[{"op":"replace","path":"/spec/template/spec/containers/0/env/2/value","value":"v2"}]'
kubectl -n $NS get rollout inventory -w                      # фаза: Progressing / Paused / Healthy / Degraded
kubectl -n $NS get httproute inventory -o jsonpath='{.spec.rules[0].backendRefs}'   # веса, которые ставит плагин
kubectl -n $NS get analysisrun                               # анализы: Successful / Failed / Inconclusive
# прервать / продолжить без анализа (то, что делает kubectl argo rollouts abort | promote --full)
kubectl -n $NS patch rollout inventory --subresource=status --type=merge -p '{"status":{"abort":true}}'
kubectl -n $NS patch rollout inventory --subresource=status --type=merge -p '{"status":{"abort":false,"promoteFull":true}}'
```

Анализу нужен трафик: без запросов к canary (меньше 50 за последние 2 минуты паузы) он проваливается и релиз прерывается.
Нагрузка — `scripts/load.js` (k6) или любые запросы к `delivery.localtest.me`.

## Prometheus и Alertmanager

```bash
kubectl -n monitoring port-forward svc/kube-prometheus-stack-prometheus 9090      # http://localhost:9090
kubectl -n monitoring port-forward svc/kube-prometheus-stack-alertmanager 9093    # http://localhost:9093
kubectl -n hephaestus-20 logs deploy/alert-sink -f                                # уведомления вебхука
```

Запросы: `sum by (destination_service_name, response_code) (rate(istio_requests_total{reporter="waypoint"}[1m]))`,
`slo:sli_error:ratio_rate5m{sloth_service="inventory"}`, `ALERTS{alertname="InventoryAvailability"}`.

## SLO как код

```bash
20-progressive-delivery/scripts/gen-slo.sh             # slo/*.yaml -> k8s/observability/prometheusrule-slo.yaml
20-progressive-delivery/scripts/gen-slo.sh --check     # то же в CI: сгенерированное совпадает с закоммиченным
20-progressive-delivery/scripts/test/slo-fixture.sh    # + подделка ловится, promtool, burn rate окон
```

## Можно ли выкатывать

```bash
20-progressive-delivery/scripts/budget-gate.sh         # политика бюджета ошибок: 0 — можно, 1 — нельзя
```

Правила — [error-budget-policy.md](error-budget-policy.md).

## Сценарии и внутренний цикл

```bash
20-progressive-delivery/scripts/drill.sh all           # ~55 минут; или 1..4 по одному
cd 20-progressive-delivery && skaffold run -p dev      # сборка Inventory + деплой без шагов canary
20-progressive-delivery/scripts/inner-loop.sh          # замер одного круга изменение -> ответ нового пода
```

Учение «инцидент» по [runbook](../../docs/runbooks/inventory-availability.md): под нагрузкой что-то ломается, и засекается
время до алерта, диагноза и восстановления.

```bash
20-progressive-delivery/scripts/incident.sh auto all   # три причины подряд, по runbook идёт скрипт: ~35 минут
20-progressive-delivery/scripts/incident.sh game       # тайная причина для человека; чинить во втором терминале
```

Результаты учений — `20-progressive-delivery/target/drills/<время>/results.md` и `target/incidents/<время>/results.md`. После `inner-loop.sh` Inventory
работает на образе Skaffold; `deploy-local.sh` возвращает образ `:jib`.

## Проверки без кластера

```bash
20-progressive-delivery/scripts/test/manifests-check.sh   # kustomize: состав, образы, шаги canary, маршрут
20-progressive-delivery/scripts/test/drill-fixture.sh     # отчёт учений
python3 20-progressive-delivery/scripts/test/incident_test.py   # диагноз и отчёт учения «инцидент»
```
