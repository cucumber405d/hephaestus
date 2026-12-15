# 26-knative — serverless на Kubernetes

**Knative** на платформе: сервисы спят в нуле подов и просыпаются по запросу или по событию. Четыре варианта
каталога из 18 (JVM, AOT, Spring AOT, native — уже опубликованные образы) стали Knative Service; события идут через
Broker и Trigger в функцию `forge-inspector` на чистом Java 25 (HTTP-сервер JDK + CloudEvents SDK, без фреймворка).
Ingress — net-gateway-api на общем Envoy Gateway платформы.

Холодный старт из нуля — первый ответ (ноутбук, kind, n=5, образы уже на узлах):

| Сервис | Медиана | Разброс |
|---|---|---|
| catalog-jvm | 5,37 с | 5,32–5,63 |
| catalog-aot | 3,59 с | 3,44–3,64 |
| catalog-aot-spring | 3,10 с | 3,07–3,54 |
| catalog-native | 1,26 с | 1,12–1,29 |
| forge-inspector (Java без фреймворка) | 1,11 с | 1,05–1,71 |

Около 1,1 с — пол самого Knative (под, queue-proxy, первая readiness, activator); всё, что выше, — цена старта
приложения. Тёплый запрос — миллисекунды.

| Проверка | Что доказывает |
|---|---|
| 10 unit-тестов функции | binary и structured CloudEvent, 202 без тела, 400 на чужое, пинг как осмотр |
| `e2e.sh` на kind | старт из нуля и тёплый; 50 соединений → несколько подов → снова ноль; ревизии 80/20 и тег `candidate`; событие будит функцию из нуля |
| `cold-start.sh` | таблица выше |

- Запуск: [docs/start.md](docs/start.md)
- Как устроено: [docs/architecture.md](docs/architecture.md)
- Сравнения и уроки: [docs/learning-notes.md](docs/learning-notes.md)
- Решение: [ADR-0036](../docs/adr/0036-knative-serverless.md)
- Дизайн и план: [specs](docs/superpowers/specs/2026-12-14-26-knative-design.md),
  [plans](docs/superpowers/plans/2026-12-14-26-knative.md)
