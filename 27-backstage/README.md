# 27-backstage — портал Hephaestus

Внутренний портал разработчика на **Backstage**: каталог всего репозитория, документация рядом с кодом и **golden
path** — форма «новое приложение», которая доходит до работающего сервиса через Git. Портал собран как настоящее
приложение Backstage (`create-app`), а не как готовый дистрибутив, — чтобы было видно, как он устроен.

```
форма в портале ──► PR: App (API из 25) + Component каталога + impact-файл
      merge ──► Argo CD (backstage-team) ──► Crossplane: база, миграция, Deployment, маршрут
      ──► приложение отвечает, в каталоге портала, его поды на вкладке Kubernetes
```

Пройдено руками: `smithy` — от формы до `smithy.backstage.localtest.me` 200 и пода в карточке за ~3 минуты после
merge (PR #70, #71).

| Что | Где |
|---|---|
| Приложение (create-app 0.9.5) | `app/`; правки: `app-config*.yaml`, `packages/app/src/secureContextPolyfill.ts` |
| Образ | `Dockerfile`, `scripts/build-image.sh` (Node в контейнере `node:24`) |
| Каталог | `catalog/` (подпроекты, системы, API 02 и 14), `catalog-team/` (заказанные приложения, читается с GitHub) |
| Шаблон golden path | `templates/new-app/` |
| Заказы | `team/` (Argo CD `backstage-team`) |
| Проверки | `scripts/test/catalog-check.sh`, `scripts/e2e.sh` |

- Запуск: [docs/start.md](docs/start.md)
- Как устроено: [docs/architecture.md](docs/architecture.md)
- Сравнения и уроки: [docs/learning-notes.md](docs/learning-notes.md)
- Решение: [ADR-0037](../docs/adr/0037-backstage-portal.md)
- Дизайн и план: [specs](docs/superpowers/specs/2026-12-16-27-backstage-design.md),
  [plans](docs/superpowers/plans/2026-12-16-27-backstage.md)
