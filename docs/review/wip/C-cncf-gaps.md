## Пробелы Cloud Native (фаза C)

Источник: `cncf/landscape` (`landscape.yml`, клон 2026-12-08), проекты уровней graduated (*) и incubating — 79.
Подкатегория покрыта, если в монорепо используется её проект CNCF.

### Покрытые подкатегории (что у нас)

| Подкатегория | У нас (подпроект) |
|---|---|
| Application Definition & Image Build | Helm* (05, платформа), Buildpacks* (03) |
| Continuous Integration & Delivery | Argo* — Argo CD, Rollouts (05, 20) |
| Database | CloudNativePG (05, платформа) |
| Streaming & Messaging | Strimzi (09+, платформа) |
| Observability | OpenTelemetry*, Prometheus* (11, 20) |
| Remote Procedure Call | gRPC (14+) |
| Scheduling & Orchestration | Kubernetes*, KEDA* (12) |
| Service Mesh / Service Proxy | Istio* (19, 20), Envoy* (Envoy Gateway, waypoint) |
| Security & Compliance | Kyverno*, cert-manager*, Keycloak (07, 21), in-toto* (аттестации 21) |
| Coordination, Container Runtime, Network | etcd, CoreDNS, containerd, CNI — внутри kind (не кандидаты) |

### Непокрытые подкатегории

Chaos Engineering (Chaos Mesh, Litmus) · Feature Flagging (OpenFeature) · Continuous Optimization (OpenCost) ·
Key Management (SPIFFE*, SPIRE*) · Container Registry (Harbor*, Dragonfly*) · Inference (KServe) ·
Automation & Configuration (KubeEdge*, Cloud Custodian, …) · Cloud Native Storage (Rook*, Longhorn, CubeFS*) ·
API Gateway (Emissary — заменитель Envoy Gateway/Spring Cloud Gateway, исключён).

### Дополнения внутри покрытых подкатегорий (письменное обоснование)

Не заменяют нашу технологию, а добавляют новую способность: **Knative*** (serverless, scale-to-zero, eventing на
CloudEvents*) и **Crossplane*** (инфраструктура как ресурсы K8s) рядом с Kubernetes/KEDA; **Dapr*** (строительные
блоки рантайма через sidecar) и **Backstage** (портал разработчика) рядом с Helm; **OpenFGA** (тонкая авторизация,
модель Zanzibar) и **Falco*** (обнаружение в рантайме) рядом с Keycloak/Kyverno. Заменители (Flux, Tekton, Linkerd,
Cilium, NATS, OPA, Jaeger, Thanos, Contour, Emissary) исключены по решению Dmitry.

### Короткий список (ранжирован)

Критерии: пробел · спрос DACH (вакансии/собеседования Java- и платформенных ролей) · посадка на домен и подпроекты ·
стоимость (ноутбук, kind).

| # | Кандидат | Пробел | Спрос DACH | Посадка на Hephaestus | Стоимость |
|---|---|---|---|---|---|
| 1 | **OpenFeature** (+ flagd) | Feature Flagging | высокий (trunk-based, A/B) | Java SDK в сервисах 19/20; флаг вместе с canary Rollouts 20 | низкая |
| 2 | **Chaos Mesh** | Chaos Engineering | средний–высокий (SRE) | ADR-0005 прямо называет Chaos Mesh/Litmus следующим шагом; сбои 08/19 из Toxiproxy — в кластер | средняя |
| 3 | **Backstage** | портал разработчика (platform engineering) | высокий в платформенных командах | каталог 22 подпроектов, TechDocs из `docs/` — мост к учебнику | средняя (Node) |
| 4 | **Crossplane*** | инфраструктура как API | высокий (platform engineering) | composition «БД + топик + секрет» для нового сервиса через provider-kubernetes/helm, без облака | средняя |
| 5 | **Knative*** + CloudEvents* | serverless, scale-to-zero, eventing | средний | быстрый старт 18 (AOT/native) + scale-to-zero; события мастерской как CloudEvents | средняя–высокая |
| 6 | **OpenFGA** | тонкая авторизация | средний, растёт | «кто видит какой заказ/наряд» поверх Keycloak 07/21; Java SDK | низкая |
| 7 | **Dapr*** | runtime building blocks | средний (часто в Microsoft-стеке) | pub/sub, state, workflow через sidecar — сравнение с нашими Spring-реализациями | средняя |
| 8 | **SPIFFE/SPIRE*** | идентичность workload'ов | низкий–средний | Istio уже выдаёт SPIFFE ID; SPIRE — явная выдача вне mesh | средняя |
| 9 | **Falco*** | обнаружение в рантайме | средний (security) | дополняет допуск Kyverno 21; на Docker Desktop/WSL2 драйвер eBPF под вопросом | риск |
| 10 | **Harbor*** | registry со сканированием | средний | заменил бы локальный registry + Trivy 21; тяжёлый | высокая |

Вне ранжирования (не CNCF): **Quarkus** — отложен в 18 как отдельный подпроект.

Рекомендация агента (5): OpenFeature, Chaos Mesh, Backstage, Crossplane, Knative — по одному на каждую крупную
дыру (поставка фич, устойчивость, платформа для разработчиков, инфраструктура как API, serverless).
