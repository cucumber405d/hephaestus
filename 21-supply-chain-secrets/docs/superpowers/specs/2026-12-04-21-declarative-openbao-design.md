# 21 — декларативный OpenBao и включение 21 в профиле full — дизайн

Дата: 2026-12-04. Автор решений: Dmitry; предложения агента помечены «(решение агента)».
Продолжение `2026-12-03-21-supply-chain-secrets-design.md` (PR #41, #42).

## Зачем

Включить 21 в профиле `full`, как 19 и 20, — чтобы Argo CD поднимал его из Git целиком, без ручных шагов, и чтобы
он переживал перезапуск ноутбука. Сейчас этому мешает OpenBao: init, распечатку и настройку делает императивный
`scripts/openbao-init.sh`, после каждого перезапуска OpenBao запечатан. Заодно — охват для учебника трёх
технологий, которых в проекте ещё нет, и закрытие самого слабого места 21 (root token и ключ распечатки в Secret):

- **static seal** OpenBao — автоматическая распечатка ключом из Secret;
- **self-initialization** OpenBao — mounts, политики, роли, Transit описаны в конфиге (Git), а не скриптом;
- **генераторы External Secrets** (`Password`) и **PushSecret** — случайные секреты рождаются в кластере и
  кладутся в OpenBao без человека и без значений в Git.

## Цели

1. **Static seal.** OpenBao распечатывается сам при каждом старте ключом (32 байта) из Secret `openbao-seal`
   (namespace `openbao`), смонтированного файлом. Ключ создаёт External Secrets: `ExternalSecret` с генератором
   `Password` (длина 32) и `refreshPolicy: CreatedOnce` — один раз, никогда не перегенерируется.
2. **Self-initialization.** Конфиг сервера (values Helm-компонента `openbao`) содержит `initialize`: KV v2 `secret/`,
   Transit и ключ `cosign-21` (ecdsa-p256), Kubernetes auth и его конфиг, политики и роли (ниже). Root token не
   возвращается и отзывается после init — его больше нигде нет.
3. **Роли Kubernetes auth (вместо root token):**
   | роль | ServiceAccount (namespace) | может |
   |---|---|---|
   | `openbao-reader-21` | `openbao-reader` (`hephaestus-21`) | читать `secret/data/hephaestus-21/oauth2` |
   | `openbao-reader-21-keycloak` | `openbao-reader` (`keycloak`) | читать `…/oauth2` и `…/users` |
   | `openbao-seeder-21` | `openbao-seeder` (`hephaestus-21`) | создавать значения в `…/hephaestus-21/*` (PushSecret) |
   | `openbao-operator-21` | `openbao-operator` (`hephaestus-21`) | читать/писать KV 21, читать открытый ключ `cosign-21` (скрипты: учения, e2e, проверка утечек) |
   | `cosign-21` | `cosign-signer` (`hephaestus-21`) | sign/verify ключом `cosign-21` (`supply.sh`) |
   Скрипты входят токеном ServiceAccount (`kubectl create token`) → `auth/kubernetes/login`; токены OpenBao — только
   в `$PRIV`, короткие (решение агента).
4. **Начальные секреты 21.** `PushSecret` с генератором `Password` кладёт в OpenBao client secrets
   (`secret/hephaestus-21/oauth2`: `ordering`, `shop-gateway`, `inventory`) и пароли тестовых пользователей
   (`…/users`: `alice`, `bob`, `admin`) **только если их ещё нет** (`updatePolicy: IfNotExists`): ротация в учении 2
   не перезаписывается. Это манифесты 21 — один путь для Argo (full) и для `deploy-local.sh` (CI, supply-chain).
5. **Порядок без гонок.** Секреты в OpenBao → ExternalSecret'ы Ready → импорт realm → сервисы. В Argo — волнами
   синхронизации и проверками здоровья; в `deploy-local.sh` — ожиданиями. Импорт realm не стартует, пока Secret
   `realm-21-secrets` не готов (оператор Keycloak импортирует realm один раз).
6. **21 в `full`.** `supplyChainSecrets: true` в `values-full.yaml`; образы — из GHCR, подписанные keyless на main
   (тег `sha-<коммит>` в `k8s/kustomization.yaml`, пакеты публичные). После `bootstrap.sh full` все Applications
   Synced/Healthy без ручных шагов; после перезапуска ноутбука — снова Healthy сами.
7. **Локальный путь (CI e2e, учения) работает дальше**: `deploy-local.sh` без `openbao-init.sh`; ConfigMap
   `kyverno/cosign-21-pub` (нужен только политике ключевой подписи — локальный registry) пишет `deploy-local.sh`
   из `transit/keys/cosign-21` через роль `openbao-operator-21`. e2e, учения 1–3, проверка утечек — зелёные.

## Не цели

- Отказоустойчивый OpenBao, ротация ключа печати, recovery keys, KMS/HSM — описать «для сравнения».
- Перенос паролей БД (CNPG) в OpenBao; изменение кода 07.
- Миграция печати существующего OpenBao (Shamir → static): на ноутбуке OpenBao создаётся заново (данные случайные).

## Анти-цели

- Ключ печати перегенерирован (новый ключ не расшифрует данные — потеря OpenBao). `CreatedOnce` обязателен и
  проверяется тестом; Secret `openbao-seal` не удаляется вместе с Application (Argo `Prune=false`/`Delete=false`).
- Посев перезаписывает существующие секреты (ломает ротацию и Keycloak).
- Секрет в Git, логах или выводе CI; root token где-либо после init.
- `full` поднимается «почти»: Application 21 Degraded до ручного действия.
- Политики OpenBao шире, чем нужно роли (принцип наименьших прав из PR #42 сохраняется).

## Ограничения

- Self-initialization выполняется **один раз, на пустом хранилище**. Изменить роли/политики позже — только новым
  хранилищем (сброс PVC) или API с правами оператора; это явно в документации (решение агента: для стенда
  достаточно; «живая» декларативная конфигурация — для сравнения).
- Версии: OpenBao 2.7.3 (чарт 0.30.8), External Secrets 2.15.0 — static seal, self-init, генераторы, PushSecret,
  `refreshPolicy` проверяются на этих версиях первым шагом плана (гейт).
- External Secrets должен быть готов раньше, чем под OpenBao сможет стартовать (Secret печати); под ждёт Secret.
- Windows Git Bash и ubuntu в CI; кластерные команды запускает Dmitry.
- `full` тяжёлый (8–10 ГБ и больше); проверка `full` — на ноутбуке Dmitry, CI проверяет профиль `supply-chain`.

## Подходы (выбран 3)

1. Ручной шаг: 21 в `full`, `openbao-init.sh` после bootstrap и перезапуска. Мало работы; `full` не поднимается сам.
2. Static seal + Job настройки (Argo hook) с логикой `openbao-init.sh` внутри. `full` поднимается сам; императивный
   скрипт лишь переезжает в кластер, нового почти нет.
3. **Декларативно (выбран):** static seal + self-initialization + генераторы ESO и PushSecret, доступ только через
   Kubernetes auth. Три новые технологии, нет root token; плата — объём и правило «self-init один раз».

## Решения после проверки строителем

- **Ключ печати и хранилище разошлись (решение Dmitry): падать громко.** Никакого самовосстановления: OpenBao
  остаётся запечатанным, Argo показывает Degraded, в `start.md` и learning-notes — рецепт одной командой (сброс PVC
  → self-init и посев заново) и объяснение: потеря ключа печати = потеря хранилища. Защита от потери — `CreatedOnce`
  у генератора и запрет Argo удалять/пересоздавать Secret `openbao-seal` и его ExternalSecret.

### Решения агента

- **Если гейт версий не пройден для одной части**, платформенные компоненты не обновляются без Dmitry. Запасной
  путь — по частям: если `PushSecret` с `IfNotExists` проверяет существование по пути, а не по свойству, раскладка
  KV меняется на «один путь — одно значение» (`secret/hephaestus-21/oauth2/ordering` и т. д.; ExternalSecret'ы,
  политики, учение 2, e2e и проверка утечек — следом). Если не работает static seal или self-init — эта часть
  уходит в Job Argo (подход 2), остальное остаётся декларативным.
- **Существующий OpenBao на ноутбуке** переводится один раз вручную: в `start.md` — команда сброса (PVC и под
  OpenBao, Secret `openbao-init`). Это миграция, а не повторяющийся шаг; новый кластер (CI, `bootstrap.sh`) её не
  требует.
- **Образы в `full`**: тег `sha-<коммит>` в `k8s/kustomization.yaml` поднимается вручную в PR включения, как в
  19/20; PR делятся так: декларативный OpenBao (профиль supply-chain, CI) → включение в `full` (тег, флаг).

## Что оставлено строителю

- HCL конфига (`seal "static"`, `initialize`) в values чарта; монтирование Secret печати; волны Argo.
- Где живут генератор ключа печати и его ExternalSecret (компонент платформы `openbao` или отдельный).
- Как Argo понимает здоровье PushSecret/ExternalSecret (встроенные проверки или `resource.customizations`).
- Что делать с `openbao-init.sh` (удалить или оставить тонкой обёрткой для ConfigMap ключа) — без root token.
- Обновление `lib.sh` (`bao_login <role>`), учений, e2e, проверки утечек, `lib-test.sh` и заглушек.
- Документация: README, start, architecture, learning-notes, ADR-0030 (дополнение), questions.md.

## Проверка успеха

- `bootstrap.sh full` на ноутбуке → все Applications Synced/Healthy, включая `supply-chain-secrets`; магазин 21
  отвечает по HTTP и HTTPS; без единой ручной команды.
- Перезапуск пода OpenBao (и ноутбука) → OpenBao распечатан сам, ExternalSecret'ы Ready.
- В кластере нет Secret с root token или ключом распечатки Shamir; `openbao-init` больше не существует.
- CI 21 (профиль supply-chain): e2e зелёный без `openbao-init.sh`; офлайн-тесты зелёные.
- Учение 2 (ротация) — 0 неудачных запросов; повторная синхронизация Argo не перезаписывает ротированный секрет.
- Секрет `openbao-seal` переживает повторную синхронизацию и пересоздание Application 21 (тот же ключ).
