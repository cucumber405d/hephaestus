# 19 — запуск

## Что нужно

JDK 25, Docker, kind, kubectl, helm (для bootstrap платформы), curl, python3. `istioctl` не нужен: всё ставит
Argo CD, а скрипты читают состояние mesh через `kubectl`. Istio добавляет к профилю istiod, ztunnel и CNI-агент
на каждом узле и waypoint; самый лёгкий профиль с mesh — `mesh` (вход, CNPG, Istio), он же в CI.

## Без mesh (Compose)

```bash
./mvnw -f 19-service-mesh/pom.xml clean spotless:apply verify   # тесты 06 + сбои, версия, Resilience4j
19-service-mesh/scripts/compose-e2e.sh                          # стенд 06 на порту 19080, без mesh
```

## С mesh (kind)

```bash
platform/bootstrap.sh mesh <git-ревизия>          # вход, CNPG, Istio ambient (или full: всё + Istio)
19-service-mesh/scripts/deploy-local.sh           # образы в kind, namespace в ambient, сервисы, waypoint
19-service-mesh/scripts/e2e.sh                    # API, перехват, STRICT, L4/L7, веса, ретраи mesh
curl -H 'Host: mesh.localtest.me' -H 'API-Version: 2' http://127.0.0.1/api/stock/ANVIL-01
```

Ревизия должна быть на GitHub: Argo CD читает репозиторий, а не рабочую копию.

## Руками

```bash
19-service-mesh/scripts/route.sh 90 10 plain      # веса v1/v2; resilient — с таймаутом и ретраями waypoint
19-service-mesh/scripts/route.sh 100 0 --dry-run  # показать HTTPRoute, не применяя
19-service-mesh/scripts/faults.sh one v1 1.0 0    # один под v1 отвечает 503 на всё
19-service-mesh/scripts/faults.sh all 0 3000      # все поды держат каждый вызов 3 с
19-service-mesh/scripts/faults.sh show | reset
kubectl -n hephaestus-19 set env deploy/ordering ORDERING_INVENTORY_RESILIENCE=r4j    # Resilience4j в Ordering
kubectl apply -f 19-service-mesh/k8s/mesh/outlier.yaml                              # outlier detection
kubectl -n hephaestus-19 exec deploy/waypoint -- pilot-agent request GET stats | grep inventory   # счётчики waypoint
```

## Сценарии

```bash
19-service-mesh/scripts/drill.sh all              # ~30 минут; или 1..6 по одному
```

Результаты — `19-service-mesh/target/drills/<время>/results.md` (таблица прогонов) и `access.md` (доступ).

## Kiali (по желанию, в платформу не входит)

Граф трафика mesh: `helm install kiali-server kiali-server --repo https://kiali.org/helm-charts -n istio-system
--set auth.strategy=anonymous`, затем `kubectl -n istio-system port-forward svc/kiali 20001`. Kiali нужен
Prometheus с метриками Istio; в платформе его нет (наблюдаемость 11 — через OTLP).
