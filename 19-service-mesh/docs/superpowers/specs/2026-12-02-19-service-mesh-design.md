# 19-service-mesh — design

## Зачем

Корневая спецификация: «Service mesh — Istio Ambient, mTLS, traffic shifting, mesh vs Resilience4j». Цель проекта —
охват технологий для учебника и собеседований. Вопрос подпроекта: **что mesh берёт на себя вместо приложения (mTLS,
политика доступа, ретраи, таймауты, выброс больных подов, переключение трафика), чего не берёт, и где граница с
Resilience4j в коде** — показать на настоящей паре сервисов, сценариями с цифрами.

## Цели / не-цели / анти-цели

**Цели**
- Сервисы — **копия 06** (Spring Cloud Gateway → Ordering → Inventory, PostgreSQL на CNPG), пакет
  `de.ibikus.appa.hephaestus.mesh.*`, артефакты `mesh-gateway`, `mesh-ordering`, `mesh-inventory`. 06 не трогаем.
- **Istio Ambient** на общей платформе: ztunnel (L4, mTLS по HBONE) на всех подах namespace `hephaestus-19`,
  **waypoint** (L7) для namespace. Остальные namespace в mesh не входят.
- **mTLS и идентичность:** `PeerAuthentication` STRICT; доказательство — под **вне mesh** не может обратиться к
  Inventory напрямую, `istioctl ztunnel-config workloads` показывает HBONE и SPIFFE-идентичности.
- **Политика доступа на двух уровнях** (после проверки строителем — с учётом того, что waypoint не выдаёт себя за
  клиента, и ztunnel перед Inventory видит идентичность waypoint, а не Ordering):
  - L7 (waypoint, `targetRefs` на Service `inventory`) — кто и что: остатки читают Ordering и Gateway,
    `POST /api/reservations` — только Ordering;
  - L4 (ztunnel, селектор подов Inventory) — порт приложения 8080 только от waypoint; порт управления 8081
    (`/actuator/faults`, к нему ходят прямо на под, мимо waypoint) — только от сервис-аккаунта `drill`. Здесь L4
    проверяет настоящую идентичность клиента — пример, где L4 достаточно.
  Проверки: под с чужим сервис-аккаунтом → отказ; Gateway на `/api/reservations` → 403; кто угодно, кроме `drill`,
  на порт 8081 → соединение сброшено; обход waypoint прямым вызовом на под:8080 → отказ.
- **Traffic shifting:** Inventory v1 и v2 (один образ, версия из переменной окружения, ответ несёт заголовок
  `X-Inventory-Version`), веса 90/10 → 50/50 → 0/100 на HTTPRoute с `parentRef` Service `inventory` (waypoint);
  под нагрузкой — без ошибок, фактическое распределение посчитано по заголовку.
- **Mesh против Resilience4j** — одни и те же сбои, матрица режимов:
  - приложение: `ordering.inventory.resilience=none` (голый клиент, как в 06) или `r4j` (таймаут, retry с
    backoff и jitter, circuit breaker — модули Resilience4j напрямую, как в 08);
  - mesh: политики устойчивости waypoint **выключены** (только mTLS) или **включены** (таймаут и ретраи на
    маршруте, outlier detection в `DestinationRule`).
  Четыре комбинации, включая «оба сразу» — **шторм ретраев** (3 × 3 попытки), посчитанный по счётчику входящих
  запросов Inventory.
- **Сбои** в самом Inventory: `/actuator/faults` (доля 5xx, задержка) **на конкретный под**, на отдельном порту
  управления 8081 (не в Service) — как Supplier в 08.
  Встроенная инъекция сбоев Istio не подходит: ретраи waypoint её не повторяют, сравнение было бы нечестным.
- **Сценарии** (`scripts/drill.sh`, нагрузка k6-подом внутри кластера, как в 18):
  1. 30 % 5xx на всех подах Inventory — четыре режима: доля ошибок у клиента, p99, запросов до Inventory;
  2. **один больной под из двух** (100 % 5xx) — circuit breaker Resilience4j видит один Service и открывается
     для всех, outlier detection выбрасывает только больной под;
  3. задержка 3 с на одном поде — таймаут в коде против таймаута маршрута (и бюджет времени Gateway → Ordering);
  4. переключение v1 → v2 под нагрузкой;
  5. mTLS и политики доступа — набор проверок «разрешено / запрещено».
  Итог — таблицы в learning-notes, «что где делать» — в ADR.
- Платформа: компонент `istio` (Argo CD, Helm-чарты base, istiod с профилем ambient, cni, ztunnel) и приложение
  `service-mesh` за флагом `serviceMesh`; CI: verify, образы, e2e на kind с Istio ambient, публикация на main.

**Не цели**
- Sidecar-режим Istio (сравнение — словами в заметках), Linkerd, Cilium mesh (заметки).
- Kiali (заметки и команда установки в start.md; в платформу не ставим).
- Mesh для Kafka/БД глубже mTLS на L4; multicluster; egress gateway.
- Замена Envoy Gateway на Istio как входа кластера.
- Изменения в 06 и 08.

**Анти-цели**
- «Включили mesh — работает» без доказательства: каждое свойство (mTLS, отказ в доступе, ретрай, выброс пода,
  веса) подтверждено сценарием или проверкой e2e.
- Сравнение режимов на разных нагрузках или при разных сбоях.
- Ретраи mesh на неидемпотентной операции без обоснования (резерв идемпотентен по `orderId` — это сказать явно).

## Подходы (выбор Дмитрия)

- Сервисы: **06** (выбрано) против пары Inventory → Supplier из 08 и против всей саги 10/12.
- Сравнение с Resilience4j: **в коде 19, переключателем режимов** (выбрано) против сравнения с цифрами 08 словами.
- Где mesh: **Istio Ambient на общей платформе через Argo CD, политики на Gateway API, API Istio — где Gateway API
  не хватает** (выбрано) против отдельного kind-кластера для 19 и против политик целиком на VirtualService.

## Состав

```
19-service-mesh/
  pom.xml                     # parent: hephaestus-parent; модули gateway, ordering, inventory
  gateway/ ordering/ inventory/   # копии 06; Ordering + режим r4j, Inventory + /admin/faults, версия, счётчик
  compose.yaml                # локальный запуск без mesh (как 06)
  k8s/
    app/                      # Deployment/Service/ServiceAccount, inventory-v1/-v2, CNPG, HTTPRoute входа
    mesh/                     # метка ambient, waypoint, PeerAuthentication, AuthorizationPolicy (L4, L7),
                              # HTTPRoute весов
    mesh/route/plain/  mesh/route/resilient/   # один HTTPRoute Inventory: веса | веса + таймаут + ретраи
    mesh/outlier/             # DestinationRule outlier detection (включается сценарием)
    overlays/local/
  scripts/  e2e.sh  deploy-local.sh  drill.sh  faults.sh  test/…   # самопроверки разборщиков
  docs/ start.md architecture.md learning-notes.md
```

Namespace `hephaestus-19`, вход `mesh.localtest.me` через Envoy Gateway → Spring Cloud Gateway (моё).

## Как устроено (решения, мои — помечены)

- **Край mesh и STRICT (моё, после проверки строителем).** STRICT на namespace ломает всех, кто приходит из-за
  mesh. Таких трое: Envoy Gateway → Spring Cloud Gateway, оператор CNPG → поды PostgreSQL (статус и 5432),
  kubelet-пробы (их ambient пропускает сам). Решение: селекторная `PeerAuthentication` PERMISSIVE для пода Gateway
  и для подов PostgreSQL — они принимают plaintext от тех, кто вне mesh, а трафик Ordering/Inventory → БД всё равно
  идёт по HBONE с mTLS (обе стороны в mesh). Альтернатива «включить `envoy-gateway-system` и `cnpg-system` в
  ambient» — в заметки. Метрики приложений сценарии читают изнутри (`kubectl exec`/`istioctl`), Prometheus
  платформы их не опрашивает. Если ambient не поддерживает селекторную `PeerAuthentication` — поды PostgreSQL
  выводятся из mesh (`istio.io/dataplane-mode: none`), что записывается в заметки, а для входа — вопрос Дмитрию.
- **Политики (моё, после проверки строителем).** Веса, таймаут и ретраи — **один** `HTTPRoute` на Service
  `inventory` (два маршрута с одним `parentRef` и одним match конфликтуют). Ретраи — поле `retry` (GEP-1731,
  экспериментальный канал Gateway API); Task 1 проверяет, что CRD платформы (их ставит Envoy Gateway) содержат
  это поле и что Istio его применяет на waypoint. Смешивать `VirtualService` и `HTTPRoute` для одного сервиса в
  ambient нельзя, поэтому если `retry` не работает — **стоп и вопрос Дмитрию** (варианты: весь маршрут Inventory на
  `VirtualService` или без ретраев mesh). Outlier detection — `DestinationRule` (его в Gateway API нет, с HTTPRoute
  совместим). Граница стандарта — отдельная глава заметок.
- **Режимы устойчивости.** `r4j` — Retry (3 попытки, экспоненциальный backoff с jitter), CircuitBreaker
  (окно по количеству, порог ошибок), TimeLimiter/таймаут клиента; параметры подобраны так, чтобы mesh-режим имел
  те же числа попыток и таймауты (моё) — иначе сравнение не про механизм, а про настройки. Переключение режима
  приложения — переменная окружения и `rollout restart`; переключение mesh-политик — `kubectl apply` одного из
  двух вариантов маршрута (`k8s/mesh/route/plain` или `…/resilient`, отличаются только `timeouts`/`retry`) плюс
  apply/delete `DestinationRule` (моё).
- **Счётчики.** Inventory считает входящие резервы в Micrometer (`inventory_reservations_received_total` по
  `pod`/`version`); Ordering — исходы вызова; waypoint — `upstream_rq_retry`, выбросы outlier detection из
  статистики Envoy (`scripts/drill.sh` читает их через `istioctl` / `/stats/prometheus`) (моё).
- **Сбои на один под (моё).** `/actuator/faults` — на порту управления 8081 (вместе с actuator), вызывается
  напрямую на IP пода из пода с сервис-аккаунтом `drill`; защищён L4-политикой (см. цели). Waypoint остаётся
  только для трафика к Services (по умолчанию `waypoint-for: service`).
- **Версии Inventory.** Два Deployment (`inventory-v1`, `inventory-v2`, метка `version`), Services `inventory`
  (все поды) и `inventory-v1`/`inventory-v2` (для backendRefs); в обычном режиме HTTPRoute шлёт 100 % в v1.
- **Платформа (моё).** Компонент `istio` (sync-wave раньше приложений) и `serviceMesh` включаются в профиле
  `full`; версии чартов — в `platform/apps/values.yaml`. Память кластера растёт на istiod, ztunnel на каждом узле и
  cni — в start.md требование к памяти Docker Desktop.

## Готово — это (моё)

Скрипты, манифесты и самопроверки пишет агент; цифры — с машины Дмитрия. Перед merge — контрольная точка: Дмитрий
одним циклом прогоняет `deploy-local.sh` и `drill.sh`, агент читает результаты и пишет таблицы в learning-notes и
ADR (по данным). CI e2e на kind зелёный, включая проверки mTLS и политик.

## Тесты

- Тесты 06 переезжают; новые: Ordering в режиме `r4j` против заглушки Inventory (WireMock или MockRestServiceServer
  — строитель): ретрай после 503, открытие circuit breaker, таймаут; Inventory: `/actuator/faults` (доля, задержка,
  сброс), заголовок версии, счётчик.
- e2e на kind: API-smoke через вход, проверки «разрешено/запрещено» (mTLS снаружи mesh, L4, L7), ретрай mesh
  виден в счётчике, веса 100/0 и 0/100.
- Самопроверки разборщиков `drill.sh` на фикстурах.

## Версии

JDK 25, Spring Boot 4.1.2, Spring Cloud 2025.1.x (как 06/08), Resilience4j 2.3.0 модулями (как 08), Istio — последний
стабильный релиз на момент Task 1 (1.30.x), Gateway API CRD — из Envoy Gateway платформы (проверить совместимость с
Istio), k6 2.4.0.

## Решения → ADR

- 0025 — service mesh платформы: Istio Ambient (не sidecar), включение по namespace, политики на Gateway API, API
  Istio — где стандарта нет.
- 0026 — устойчивость: что в mesh (mTLS, доступ, таймауты, ретраи идемпотентного, выброс подов, веса), что в коде
  (fallback, бизнес-ретраи, circuit breaker с прикладным ответом), и почему не оба сразу.

## Документация и CI

README, `docs/start.md`, `docs/architecture.md` (схема L4/L7, путь запроса через ztunnel и waypoint),
`docs/learning-notes.md` (таблицы сценариев, граница Gateway API / Istio API, ambient против sidecar, Linkerd,
Kiali), ADR, вопросы в `docs/textbook/questions.md`. CI `19-service-mesh.yml`: verify → images → e2e на kind
(Istio ставится теми же Helm-чартами, версиями и values, что компонент `istio` платформы, — моё, после проверки
строителем) → publish на main.

## За строителем

Точные пороги Resilience4j и mesh (при условии «одинаковые числа»), WireMock против MockRestServiceServer, формат
CSV сценариев, способ чтения статистики waypoint, размер раннера CI под Istio + CNPG + три сервиса.
