---
status: accepted
date: 2026-12-02
decision-makers: Dmitry
scope: платформа, 19 (сервисы, которые включаются в mesh)
---

# ADR-0025: Service mesh платформы — Istio Ambient по namespace; политики на Gateway API, API Istio — где стандарта нет

## Контекст и проблема

Сервисам нужны mTLS и идентичность между собой, политика доступа «кто кого и что вызывает», управление трафиком
(веса, таймауты, ретраи) — и всё это не в коде каждого сервиса. Платформа (kind, Argo CD, Envoy Gateway на входе)
mesh не имела. Вопрос: какой mesh, как включать и на каком API писать политики.

## Движущие факторы

- Не трогать подпроекты, которым mesh не нужен; не менять вход кластера (Envoy Gateway).
- Ноутбук: память на под и рестарты подов при обновлении прокси имеют значение.
- Учебная цель: видеть границу стандарта (Gateway API) и вендорского API.

## Рассмотренные варианты

- Istio Ambient: ztunnel (L4) на узле, waypoint (L7) на namespace, включение меткой.
- Istio sidecar: Envoy в каждом поде.
- Linkerd (sidecar) или Cilium mesh (eBPF).
- Отдельный kind-кластер только для 19.

## Решение

Выбран **Istio Ambient** как компонент `istio` платформы (Argo CD, Helm-чарты base, istiod, cni, ztunnel),
включение **по namespace** (`istio.io/dataplane-mode: ambient` + waypoint), потому что mTLS и L4 получаются без
прокси в поде и без рестартов, L7 — только там, где поставлен waypoint, а остальные namespace не затронуты.
Политики пишутся на **Gateway API** (HTTPRoute: веса, таймауты, ретраи) и на API Istio только там, где стандарта
нет: `PeerAuthentication`, `AuthorizationPolicy`, `DestinationRule` (outlier detection). `VirtualService` для
сервисов с HTTPRoute не используется — в ambient их смешивать нельзя.

### Последствия

- Хорошо: mTLS и доступ «из коробки», проверено e2e (под вне mesh — обрыв от сервиса без политик, без STRICT —
  200; L7 403; L4 по порту); веса без рестартов; прокси не в поде — Job и рестарты подов не зависят от mesh.
- Плохо: STRICT требует явного «края» (PERMISSIVE для входа и PostgreSQL); L4-политика за waypoint видит waypoint,
  а не клиента; поле `retry` HTTPRoute — экспериментальный канал Gateway API (CRD от Envoy Gateway 1.5.1
  experimental) и в Istio не повторяет таймауты попыток; счётчики Envoy по кластерам надо включать
  (`proxyStatsMatcher`); Istio 1.30 требует Gateway API CRD 1.5.x — обновлять вместе с Envoy Gateway.
