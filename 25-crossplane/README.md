# 25-crossplane — платформа как API

Платформенная команда даёт продуктовым командам свои ресурсы Kubernetes: **`Database`** и **`App`** в группе
`platform.hephaestus.ibikus.de`. За ними **Crossplane v2** собирает кластер CloudNativePG, Job миграций, Deployment,
Service и HTTPRoute и держит их в заявленном состоянии. Облака нет: «инфраструктура» здесь — ресурсы в кластере.

Заказ команды — каталог 02 (уже опубликованный образ) со своей базой, 12 строк
([team/catalog-app.yaml](team/catalog-app.yaml)) вместо ~215 строк `platform/components/catalog`:

```yaml
apiVersion: platform.hephaestus.ibikus.de/v1alpha1
kind: App
metadata:
  name: catalog
spec:
  image: ghcr.io/cucumber405d/hephaestus/containers-ci-catalog:sha-d730159
  replicas: 1
  host: crossplane.localtest.me
  database:
    size: small
```

| Проверка | Что доказывает |
|---|---|
| `crossplane composition render` (6 фикстур, без кластера) | каждая композиция даёт ожидаемые ресурсы на каждой стадии (база → миграция → приложение) |
| `e2e.sh` на kind | App Ready и отвечает через ingress; масштаб по spec; удалённый Deployment возвращается; невалидная Database отклонена API; удаление App убирает всё, включая базу |

- Запуск: [docs/start.md](docs/start.md)
- Как устроено: [docs/architecture.md](docs/architecture.md)
- Сравнения и уроки: [docs/learning-notes.md](docs/learning-notes.md)
- Решение: [ADR-0035](../docs/adr/0035-crossplane-platform-apis.md)
- Дизайн и план: [specs](docs/superpowers/specs/2026-12-12-25-crossplane-design.md),
  [plans](docs/superpowers/plans/2026-12-12-25-crossplane.md)
