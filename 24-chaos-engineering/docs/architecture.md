# 24 — как устроено

## Что ломаем

```
probe (curl-под в hephaestus-24)
   │  GET http://inventory/api/supply/{r4j|sccb|spring}/ANVIL-01   ← запросы изнутри namespace, не через ingress
   ▼
Inventory (1 реплика: состояние breaker'ов живёт в поде)
   ├─ r4j:    Retry(3) → CircuitBreaker(окно 10) → HTTP (connect 500 мс, read 1 с)
   ├─ sccb:   CircuitBreaker + time limiter → HTTP
   ├─ spring: @Retryable(3) + @ConcurrencyLimit → HTTP          (без breaker'а)
   │     нет ответа → последний живой ответ из Redis (source: cache, fetchedAt) или 503
   ├──► Supplier  (/api/offers/{sku}; /admin/stats считает дошедшие вызовы)
   └──► Redis     (без персистентности)
```

Логика устойчивости — копия 08 без изменений. Toxiproxy остался только в интеграционных тестах копии (Testcontainers);
в кластере сбои вносит Chaos Mesh.

## Chaos Mesh на платформе

Компонент `chaosMesh` (Helm-чарт 2.8.8, namespace `chaos-mesh`): контроллер, daemon на каждом узле (привилегированный,
runtime containerd как у kind), свой DNS-сервер для DNSChaos, dashboard без логина и без ingress. Две настройки
появились после поломки: чарт генерирует CA и сертификаты при рендере, Argo CD рендерит заново при каждом обновлении —
у контроллера и daemon оказывались сертификаты разных CA, и HTTPChaos не внедрялся; на свежем кластере в CI сертификат
вебхука и его caBundle пришли из разных рендеров (повтор синхронизации), и вебхук отвергал эксперименты. Поэтому mTLS
между контроллером и daemon выключен (локальный кластер), сертификат вебхука выдаёт **cert-manager** (компонент
`certManager` в профиле `chaos`, Chaos Mesh — волна после него), caBundle вписывает его cainjector, а Argo CD это поле
не трогает (`ignoreDifferences` + `RespectIgnoreDifferences`).

Application `chaos-engineering` разворачивает только сервисы. **Эксперименты не под Argo CD**: их применяют и убирают
скрипты, иначе selfHeal воссоздавал бы завершённые сбои.

## Как механизм вносит сбой

| Вид | Как работает | Что требует от цели |
|---|---|---|
| NetworkChaos | `tc netem` в сетевом namespace пода (задерживает каждый пакет) | модуль `sch_netem` в ядре |
| PodChaos | kill — удаление пода; failure — подмена образа на pause | — |
| HTTPChaos | iptables перенаправляет порт на прокси Chaos Mesh в поде | HTTP без TLS |
| StressChaos | процессы stress-ng в cgroup контейнера | — |
| DNSChaos | переписывает `/etc/resolv.conf` контейнера на DNS-сервер Chaos Mesh | **запись в корневую ФС** |
| TimeChaos | правит vDSO (`clock_gettime`) работающих процессов через ptrace | процесс уже запущен |
| Workflow | последовательность/параллель шаблонов, StatusCheck с прерыванием | — |

## Скрипты

`chaos.sh <ID>` для каждого эксперимента:
1. Свежие поды Inventory и Supplier: окна breaker'ов пусты, сеть Supplier чистая.
2. Прогрев: все три механизма отвечают live, кэш наполнен.
3. Внедрение и ожидание `AllInjected`.
4. Проверка, что сбой виден: например, Supplier отвечает за 3 с.
5. Проверка гипотезы.
6. Удаление сбоя в trap. Ждём 60 с, затем принудительно снимаем финализатор.
7. Проверка восстановления и строка `RESULT`.

`check-experiments.py` не пускает эксперимент за `hephaestus-24`, без меток или без длительности.
`capability.sh` пробует каждый вид сбоя на одноразовых подах. `drills.sh` гоняет всё и пишет `results.md`.
