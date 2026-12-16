# 27-backstage — дизайн

Пятый, последний из подпроектов Cloud Native (23 OpenFeature, 24 Chaos Mesh, 25 Crossplane, 26 Knative,
**27 Backstage**). Цель проекта — охват технологий для учебника и собеседований. Вопрос подпроекта: **внутренний
портал разработчика** — как платформа становится продуктом: каталог того, что есть, документация рядом с кодом и
golden path «заказать новое приложение», который доходит до кластера через Git.

## Намерение и почему

В репо есть всё, что портал связывает: 27 подпроектов, API (OpenAPI каталогов, gRPC и AsyncAPI из 14), Docs as Code в
`docs/`, GitOps (Argo CD), платформенные API `App`/`Database` (25). Backstage собирает это в одно место и даёт
команде путь «форма → PR → Argo CD → Crossplane → поды», не требуя знать, что внутри. Портал собран как настоящее
приложение Backstage — чтобы было видно, как он устроен (приложение, плагины, backend-модули).

## Цели

- **Своё приложение Backstage** (`npx @backstage/create-app`, последняя версия на момент Task 1) в `27-backstage/app`;
  сгенерированный код коммитится как есть, правки — в немногих файлах (backend-плагины, `app-config*.yaml`,
  Dockerfile). Образ — CI (Node, yarn, multi-stage), GHCR `hephaestus/backstage`.
- **На платформе:** официальный Helm-чарт `backstage/backstage` с нашим образом, PostgreSQL — CNPG, хост
  `backstage.localtest.me`, профиль `backstage`.
- **Каталог Hephaestus:** System(ы) по темам, Component на каждый подпроект, API-сущности (OpenAPI каталогов,
  gRPC/AsyncAPI из 14), Group-владелец; сущности — в `27-backstage/catalog/` (другие подпроекты не трогаем).
- **TechDocs:** документация подпроектов из их `docs/` (минимальный набор: корень, 25, 26, 27; механизм позволяет
  добавить остальные), builder `local` в образе.
- **Golden path — Software Template «новое приложение»:** форма (имя, образ, хост, реплики, размер базы) →
  `App` (API из 25) в `27-backstage/team/<имя>.yaml` → **PR в GitHub** (`publish:github:pull-request`); после merge
  Argo CD (Application `backstage-team`) применяет, Crossplane собирает базу и приложение.
- **Плагин Kubernetes (тонкий срез):** карточка компонента показывает его поды на kind (read-only ServiceAccount).
- Проверки, документы, ADR-0037, сравнение Backstage / Port / Cortex / Red Hat Developer Hub, вопросы «Backstage».

## Не цели

- Свои плагины Backstage (только подключение готовых); новая фронтенд-система глубже того, что даёт create-app.
- Плагин Argo CD, поиск по внешним источникам, Scorecards, аутентификация через внешний IdP (только guest).
- Каталог из GitHub discovery (сущности — файлами в 27).
- TechDocs всех 27 подпроектов сразу.

## Анти-цели

- Портал, который применяет ресурсы в кластер в обход Git (`kubectl apply` из шаблона).
- Токен GitHub в репо, в логах или в образе.
- Шаблон, проверить который можно только руками в браузере.
- Каталог, который врёт: сущность без реального подпроекта или подпроект без сущности.

## Ограничения

- Node — LTS, который требует create-app на момент Task 1; yarn по шаблону create-app. Код TypeScript/конфиг — по
  соглашениям репо (английский в коде, YAML, скриптах; русский в docs).
- GitHub-токен: fine-grained, только репо `cucumber405d/hephaestus`, права contents + pull requests; Secret в kind,
  создаёт Dmitry (скрипт читает из переменной окружения, не печатает).
- Namespace портала `backstage`; namespace заказанных приложений `hephaestus-27`; группа API из 25.
- Профиль `backstage` = minimal + Crossplane + platformApis (25) + портал + `backstage-team`; профиль full — тоже.
- Образ большой (сотни МБ) и сборка долгая — допустимо; в CI кэш yarn.
- Impact-файлы, вопросы в `docs/textbook/questions.md`.

## Подходы

- **Ядро (выбрано B, Dmitry):** A — портал Hephaestus (каталог + TechDocs); **B — A + golden path (Software
  Template → App из 25)**; C — A + операционный вид (Kubernetes, Argo CD). Тонкий срез C — плагин Kubernetes
  (предложение Claude, Dmitry не возражал).
- **Как собран портал (выбрано 1, Dmitry):** **1 — своё приложение из create-app, образ в GHCR, Helm-чарт на kind**;
  2 — готовый дистрибутив с динамическими плагинами (Red Hat Developer Hub community) — только YAML, но учим чужой
  дистрибутив; 3 — только `yarn dev` локально — нет портала на платформе и e2e.
- **Куда шаблон кладёт результат (выбрано a, Dmitry):** **a — PR в GitHub, дальше GitOps** (токен в kind, в CI —
  dry-run); b — `kubernetes:apply` в кластер (обход GitOps); c — оба.

## Решения

- **Приложение:** `27-backstage/app` из create-app; backend: catalog, scaffolder (+ модуль GitHub), techdocs,
  kubernetes, auth guest, search по умолчанию; `app-config.production.yaml`: база из env (CNPG Secret), интеграция
  GitHub из env `GITHUB_TOKEN`, каталог — локации из образа/репо, kubernetes — in-cluster ServiceAccount.
- **Каталог:** `27-backstage/catalog/` — `all.yaml` (Location на остальные файлы), `systems.yaml`, `components.yaml`
  (27 подпроектов + портал), `apis.yaml`, `groups.yaml`. Проверка: каждый каталог подпроекта `NN-*` имеет Component
  (скрипт-фикстура в CI), и наоборот.
- **Шаблон:** `27-backstage/templates/new-app/template.yaml` + `skeleton/app.yaml` (App из 25, поля формы →
  `spec`), шаги `fetch:template` → `publish:github:pull-request` (ветка `backstage/new-app-<имя>`) → `catalog:register`
  не нужен (PR ещё не смержен) — вывод: ссылка на PR.
- **Доставка:** компонент `backstage` (Helm-чарт, namespace `backstage`, CNPG Cluster, HTTPRoute, read-only
  ClusterRole для плагина Kubernetes), Application `backstage-team` (путь `27-backstage/team`, namespace `hephaestus-27`).
- **Проверки:**
  - `scripts/test/catalog-check.sh` (без кластера): YAML валиден, `kind`/`metadata.name` уникальны, каждый подпроект
    ↔ Component; шаблон рендерится в валидный App (сравнение с фикстурой через dry-run на кластере в e2e);
  - `scripts/e2e.sh` на kind: портал отвечает (`/healthcheck`), API каталога возвращает все Component, TechDocs 26
    отдаёт страницу, **dry-run шаблона** (`POST /api/scaffolder/v2/dry-run`) даёт файл `team/<имя>.yaml` с
    ожидаемым App и шаг публикации без исполнения, плагин Kubernetes отдаёт поды компонента каталога 02;
  - ручной сценарий (start.md): форма в UI → PR в GitHub → merge → App Ready → поды в карточке.
- **CI** `27-backstage.yml`: checks (catalog-check, рендер платформы), build (yarn install/tsc/test, образ), e2e-kind
  (bootstrap `backstage`, образ в kind, `e2e.sh`), publish образа на main.

## Что остаётся строителю

Точные версии (create-app, Node, Helm-чарт, плагины), раскладка систем каталога, поля формы и их валидация, способ
доставки образа в kind в CI (kind load), детали TechDocs (mkdocs.yml подпроектов), значения ресурсов портала.

## Открытые риски

- Сборка образа Backstage долгая и тяжёлая для раннера/ноутбука.
- Версии плагинов и фронтенд-система быстро меняются; create-app на момент Task 1 может отличаться от документации.
- Dry-run scaffolder'а и `publish:github:pull-request`: поведение без токена в CI — проверить в Task 1/шаблоне.
- Память kind: портал + база + Crossplane + платформа minimal.
