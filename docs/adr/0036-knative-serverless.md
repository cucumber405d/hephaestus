---
status: accepted
date: 2026-12-15
decision-makers: Dmitry
scope: 26, платформа (профиль knative)
---

# ADR-0036: Serverless — Knative через Operator, net-gateway-api на Envoy Gateway, каталоги 18 и функция на чистом Java

## Контекст и проблема

В репо есть автоскейлинг (HPA, KEDA в 12), прогрессивная доставка (Argo Rollouts в 20), события (Kafka в 09/10) и
замеры старта Java (18). Нет масштаба до нуля по запросам, ревизий с разделом трафика как свойства платформы и
событий, которые будят обработчик. Вопрос: как добавить serverless на платформу, на чём его показать и что меряем.

## Движущие факторы

- Один ingress платформы; ничего не ломать в других профилях.
- Цифры холодного старта, которые честно связывают 18 с задержкой первого запроса.
- Обе половины Knative для учебника; профиль без Kafka.
- Обработчик событий на Java, чей старт тоже меряется.

## Рассмотренные варианты

- Ядро: A — только Serving; B — только Eventing (с Kafka); C — Serving + тонкий срез Eventing.
- Установка и сеть: Operator + net-gateway-api на Envoy Gateway; release-YAML + Kourier; Operator + Kourier.
- Обработчик: своя функция на чистом Java 25; готовый `event-display` (Go); Spring Cloud Function.

## Решение

**C**, **Knative 1.24 через Operator** (чарт v1.24.0), ingress **net-gateway-api на общем Envoy Gateway v1.8.3**
(протестирован Knative на v1.6.2 — у нас работает), cluster-local — свой Gateway с ClusterIP. **Serving** — четыре
образа каталога 18 как Knative Service (min-scale 0); **Eventing** — PingSource → Broker (MT, InMemoryChannel) →
Trigger → **`forge-inspector` на чистом Java 25** (HTTP-сервер JDK, CloudEvents SDK). Ревизии `catalog-rev` вне
Argo CD — их применяют скрипты.

### Последствия

- Хорошо: холодный старт измерен (медианы 5,37 / 3,59 / 3,10 / 1,26 с, функция 1,11 с — пол Knative ~1,1 с);
  e2e на kind в CI; один ingress.
- Хорошо: найдены и описаны ловушки (тело ответа подписчика, AOT и `@Conditional`, проверка Gateway, правки pod spec).
- Плохо: activator и queue-proxy в пути каждого запроса; холодный старт Spring — секунды.
- Плохо: net-gateway-api в бете; Service-«зонд» `knative-external` знает метки и порт 10080 Envoy Gateway.
- Плохо: InMemoryChannel теряет события при рестарте; ревизии не под GitOps.

### Подтверждение

10 unit-тестов функции, `e2e.sh` на kind (CI `26-knative.yml`), `cold-start.sh` (learning-notes 26).

## Плюсы и минусы вариантов

### Release-YAML + Kourier

- Хорошо: путь по умолчанию в документации, стабильно.
- Плохо: второй прокси рядом с Envoy Gateway, лишний переход к хост-порту 80.

### Только Serving / только Eventing

- Плохо: половина Knative для учебника; Eventing с Kafka — тяжёлый профиль.

### `event-display` / Spring Cloud Function

- Плохо: не Java или старт в секундах — для scale-to-zero слабая демонстрация.

## Дополнительно

Связано с ADR-0023/0024 (варианты старта 18), ADR-0027 (Argo Rollouts), ADR-0035 (Crossplane).
