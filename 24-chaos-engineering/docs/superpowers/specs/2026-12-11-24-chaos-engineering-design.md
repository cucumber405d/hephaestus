# 24-chaos-engineering — дизайн

Второй из пяти подпроектов Cloud Native (23 OpenFeature, **24 Chaos Mesh**, 25 Crossplane, 26 Knative, 27 Backstage).
Цель проекта — охват технологий для учебника и собеседований. Вопрос подпроекта: **как проверять устойчивость в
Kubernetes декларативно** — сбой как ресурс в git, гипотеза как автоматическая проверка ok/FAIL — и чем это
отличается от Toxiproxy в 08 и от сбоев, которые сервис вносит сам (19).

## Намерение и почему

В 08 гипотезы устойчивости (таймауты, retry, circuit breaker, bulkhead, кэш как fallback) проверены в Compose:
Toxiproxy (задержка, обрыв) и `/admin/faults` в Supplier. 24 переносит **те же сервисы и те же гипотезы** на kind и
проверяет их Chaos Mesh, без прокси и без кода сбоев в приложении, а затем идёт туда, куда Toxiproxy не достаёт:
убийство пода, CPU, DNS, время, сценарий из нескольких сбоев.

## Цели

- Сервисы 08 (Inventory с тремя механизмами устойчивости, Supplier, Redis, Postgres) на kind под Argo CD.
- Chaos Mesh — компонент платформы, профиль `chaos`.
- Эксперименты — файлы ресурсов Chaos Mesh в git, каждый с гипотезой; скрипт применяет, нагружает, проверяет,
  убирает: ok/FAIL и цифры.
- Повтор гипотез 08 (E1–E3) + новые классы сбоев (E4–E7) + один Workflow со StatusCheck (W).
- CI: короткое подмножество (E1, E2) на kind в каждом PR; полный набор — учение на ноутбуке с `results.md`.
- Документы, ADR-0034, сравнение Toxiproxy / сбои в коде / Chaos Mesh, вопросы учебника.

## Не цели

- Изменение логики устойчивости 08 (копия как есть; если эксперимент найдёт дефект — фиксируем отдельным решением).
- IOChaos, KernelChaos, JVMChaos, физические узлы, облако.
- Постоянный хаос по расписанию через Argo CD (вариант C) — только раздел в learning-notes.
- Chaos Dashboard наружу через ingress.

## Анти-цели

- Хаос, задевающий другие namespace платформы (Argo CD, CNPG, gateway): каждый эксперимент ограничен
  `hephaestus-24` и метками.
- «Зелёный» эксперимент, который ничего не проверил: каждая проверка сначала видит сбой (например, задержку на
  прямом вызове), потом защиту.
- Эксперимент, оставшийся в кластере после FAIL или Ctrl+C (скрипт удаляет ресурсы в trap).

## Ограничения

- kind на Docker Desktop (Windows, WSL2-ядро): NetworkChaos нужен `sch_netem` в ядре, TimeChaos — ptrace/vDSO,
  chaos-daemon привилегированный. **Первая задача плана — проверка, что каждый вид сбоя вообще работает на этом
  ядре** (и на раннере GitHub); что не работает — выпадает с записью в learning-notes.
- Chaos Mesh **v2.8.8** (Helm-чарт `chaos-mesh`), runtime `containerd`, socket `/run/containerd/containerd.sock`,
  `dnsServer.create: true` (для DNSChaos).
- JDK 25, существующие соглашения: пакеты `de.ibikus.appa.hephaestus.chaos.*`, артефакты `chaos-inventory`,
  `chaos-supplier`, образы `hephaestus/chaos-*:jib`, namespace `hephaestus-24`, хост `chaos.localtest.me`,
  impact-файлы, английский в коде, русский в docs.

## Подходы (выбран A)

- **A. Эксперименты гоняют скрипты (выбран Dmitry).** Один эксперимент — один файл; скрипт: apply → нагрузка →
  проверка гипотезы по ответам Inventory (`status`, `source: live|cache`, время) и `/admin/stats` Supplier → delete.
  Плюс один Workflow как демонстрация сценария. Плюсы: гипотеза = отдельная проверка, легко взять подмножество в CI,
  понятна причина FAIL. Минус: оркестрация в bash.
- **B. Всё ведёт Workflow.** Минус: проверки идут по таймингу Workflow, локализация ошибок хуже, CI хрупкий.
- **C. Хаос через GitOps (Schedule под Argo CD) + алерты Prometheus.** Минусы: тяжёлый мониторинг, постоянный хаос
  мешает другим подпроектам на общем kind, конфликт selfHeal с завершёнными экспериментами. Описывается в
  learning-notes как альтернатива.

## Решения

- **Субъект — копия 08** (как 23 копировал 06): `inventory`, `supplier`, их тесты; Toxiproxy из Compose и
  `toxiproxy/` не переносятся (Compose остаётся для быстрой проверки копии, без Toxiproxy). `/admin/faults` Supplier
  остаётся в коде (часть копии), эксперименты его не используют: HTTP-сбой вносит HTTPChaos.
- **Платформа:** компонент `chaosMesh` (Application через Helm, namespace `chaos-mesh`), компонент приложения
  `chaosEngineering` (Application, путь — локальный overlay в профиле `chaos`, `k8s/` с GHCR — в `full`, как в 23).
  Профиль `chaos` = minimal + оба. Dashboard включён, доступ — `kubectl port-forward`, `securityMode: false`
  (только локальный кластер).
- **Эксперименты в `24-chaos-engineering/chaos/`**, применяются скриптами, не Argo CD (Argo не должен воссоздавать
  завершённые эксперименты). Каждый — с `mode: all`, `selector.namespaces: [hephaestus-24]` и меткой сервиса,
  с явной `duration`.
- **Сигналы:** ответы `GET /api/supply/{r4j|sccb|spring}/{sku}` (как в 08), `GET/DELETE /admin/stats` Supplier
  (счётчик вызовов), время ответа; запросы идут из пода-пробы в namespace (не через ingress — чтобы сбой ingress не
  путался с сбоем сервиса).

## Эксперименты и гипотезы

| № | Ресурс | Сбой | Гипотеза (ok, если…) |
|---|---|---|---|
| E1 | NetworkChaos `delay` 1500 ms, Inventory → Supplier | как toxic latency 08 | read timeout 1 s срабатывает; r4j и sccb после окна breaker'а отвечают из кэша быстро; spring отвечает 503/кэш через ~3,6 s |
| E2 | PodChaos `pod-failure` Supplier, 60 s | «поставщик лежит» | retry storm: spring доносит до Supplier 3 вызова на запрос, breaker'ы — не больше окна (≤ ~10 + пробы); ответы из кэша |
| E3 | HTTPChaos `abort`/`replace code 503` на порт Supplier | как `/admin/faults` 5xx, но без кода | 5xx — отказ: ретраится и открывает breaker; 404 по-прежнему не ретраится |
| E4 | PodChaos `pod-kill` Redis | кэш пропал | живые ответы идут (ошибки кэша глотаются); после возврата Redis кэш снова наполняется |
| E5 | StressChaos CPU на Inventory | нехватка CPU | ответы корректны; рост задержки и отказы bulkhead **измеряются** (n=1, без порога) |
| E6 | DNSChaos `error` на имя supplier для Inventory | DNS не резолвит | отказ без ожидания connect timeout; breaker открывается; ответы из кэша |
| E7 | TimeChaos −1 h (CLOCK_REALTIME) на Inventory | часы сдвинуты | breaker и таймауты не меняются (JVM меряет интервалы по `nanoTime`, CLOCK_MONOTONIC); `fetchedAt` в ответах из кэша сдвинут — видимый урок |
| W | Workflow: E1 → E4 → E2 последовательно, StatusCheck HTTP на readiness Inventory | сценарий | Workflow доходит до конца; при искусственно провальном StatusCheck — прерывается сам (abort) |

## Скрипты

- `deploy-local.sh` — как в 23 (jib → kind load → ждёт Application, базы, сервисы).
- `chaos.sh <E1..E7|W>` — один эксперимент: проба, apply, проверка, delete в trap; печатает ok/FAIL и цифры.
- `drills.sh` — все эксперименты подряд → `target/drills/<время>/results.md` (`drill_report.py` + фикстура).
- `chaos-ci.sh` — E1 и E2 (CI).
- Проверка манифестов: каждый эксперимент ограничен `hephaestus-24`, имеет `duration`, известный вид сбоя.

## CI

`24-chaos-engineering.yml`: verify (тесты копии), checks (скрипты, фикстура отчёта, рендер, ограничение
экспериментов), e2e-kind (bootstrap `chaos`, deploy, `chaos-ci.sh`), publish на main. Полный набор — не в CI.

## Что остаётся строителю

Длительности и число запросов в каждом эксперименте (по ориентирам 08: 12 запросов на механизм, окно breaker 10),
точные пороги времени (с запасом для раннера), формат `results.md`, конкретный StatusCheck для демонстрации abort.

## Открытые риски

- Работают ли NetworkChaos/TimeChaos/DNSChaos/HTTPChaos на ядре Docker Desktop и раннере — проверка первой задачей.
- Ресурсы: minimal + Chaos Mesh + 24 на ноутбуке (Chaos Mesh — контроллер, daemon на каждом узле, DNS-сервер).
