# 21-supply-chain-secrets — дизайн

Дата: 2026-12-03. Автор решений: Dmitry; предложения агента помечены «(решение агента)».

## Зачем

Охват темы «безопасность поставок» для учебника и собеседований (корневая спецификация, волна 2, №21: CycloneDX
SBOM, Trivy, Cosign, External Secrets + OpenBao, cert-manager, Kyverno) — на живом примере, с измеренными учениями,
как в 19 и 20. Две половины одной истории: **что именно запущено в кластере** (образ собран нами, подписан нашим
ключом, к нему приложены SBOM и результат сканирования, кластер это проверяет при допуске) и **чем оно
пользуется** (секреты не лежат в Git, приходят из хранилища и ротируются; TLS выдаёт и продлевает cert-manager).

## Цели

1. Сервисы 07 (Gateway BFF, Ordering, Inventory; код не меняется — как 20 переиспользовал 19) в namespace
   `hephaestus-21`, со своим realm `hephaestus-21` в платформенном Keycloak.
2. **Цепочка поставки:** образы собираются Jib в **локальный registry**, подключённый к kind (вместо `kind load`);
   к каждому образу — **SBOM CycloneDX** и **отчёт Trivy** как cosign-аттестации; образ и аттестации
   **подписаны Cosign ключом из OpenBao Transit** (`hashivault://…`: закрытый ключ не покидает OpenBao).
3. **Допуск:** Kyverno в namespace `hephaestus-21` — **Enforce**: образ только из нашего registry (или GHCR этого
   репозитория), подпись проверяется открытым ключом, обязательна аттестация SBOM и аттестация Trivy без
   уязвимостей CRITICAL; образ — по digest (Kyverno подменяет тег на digest). Во всех остальных namespace — те же
   правила в **Audit** (отчёты PolicyReport, ничего не блокируется).
4. **Второй корень доверия (keyless):** публикация на main (`publish-image.yml` для образов 21) подписывает образы
   в GHCR **keyless** (GitHub OIDC → Fulcio, запись в Rekor) и прикладывает SBOM; политика Kyverno принимает и такую
   подпись (issuer `https://token.actions.githubusercontent.com`, subject — workflow этого репозитория). Сравнение
   «ключ против keyless» — в ADR и learning-notes.
5. **Секреты:** OpenBao (standalone, хранилище Raft, один под) — источник; **External Secrets Operator** входит в
   OpenBao через Kubernetes auth и создаёт Secret'ы. Client secrets OAuth2 (`ordering`, `shop-gateway`,
   `inventory`) из OpenBao попадают и в приложения, и в **импорт realm** Keycloak (placeholders
   `KeycloakRealmImport`), — один источник вместо двух захардкоженных копий в 07. В Git нет ни одного секрета 21.
6. **Ротация:** новое значение в OpenBao → ESO обновляет Secret (refreshInterval) → поды подхватывают (рестарт по
   аннотации-хэшу Secret или Reloader — решение строителя, см. ниже); измеряется время от записи до работы с новым
   секретом.
7. **TLS:** cert-manager: самоподписанный корень → CA `ClusterIssuer` → сертификат для `secure-shop-21.localtest.me`
   на HTTPS-listener платформенного Gateway (Envoy Gateway); короткий срок жизни сертификата на стенде, чтобы
   увидеть продление. Issuer Keycloak остаётся `http://keycloak.localtest.me/...` (решение агента: не ломать OIDC
   07 и браузерный вход).
8. **Учения** с цифрами (n=1, ноутбук): неподписанный образ; подпись чужим ключом; образ с CRITICAL (заведомо
   старый базовый образ); подмена тега после подписи (digest); ротация секрета; продление сертификата.
9. CI `21-supply-chain-secrets.yml`: проверки (фикстуры, рендер манифестов и платформы, сверка политик Kyverno
   офлайн через `kyverno test`/`kyverno apply` на фикстурах) и e2e на kind с профилем `supply-chain`.
10. Документация: README, start, architecture, learning-notes, ADR-0029 (подпись и допуск: ключ в OpenBao +
    keyless, Kyverno) и ADR-0030 (секреты: OpenBao + External Secrets против Sealed Secrets/SOPS/Vault).

## Не цели

- Не менять код 07 (только конфигурация и манифесты).
- Не включать Enforce на весь кластер: остальные подпроекты используют неподписанные образы.
- Не делать OpenBao отказоустойчивым (один под, ключ распечатки в Secret — учебное упрощение, явно описанное).
- Не переводить Keycloak/весь вход на HTTPS и не делать mTLS между сервисами (это 19).
- SLSA provenance уровня 3, Rekor свой, политика по лицензиям из SBOM — «для сравнения» в learning-notes.

## Анти-цели

- Политика, которая «проверяет», но пропускает неподписанное (Audit там, где обещан Enforce; совпадение по тегу,
  а не по digest; `mutateDigest` выключен). Каждое учение «должно быть отклонено» проверяет отказ API-сервера с
  сообщением Kyverno, а не отсутствие пода.
- Секрет в Git, в логах скриптов или в выводе CI (включая root token и ключ распечатки OpenBao).
- Учение, которое ломает соседние подпроекты (политики Enforce выходят за `hephaestus-21`).

## Ограничения

- Windows Git Bash у Dmitry и ubuntu в CI; все сборки и кластерные команды запускает Dmitry; Maven Central из среды
  агента недоступен.
- Образы, загруженные `kind load`, не лежат в registry — их подпись не проверить; отсюда локальный registry.
  **Риск (гейт плана):** одна и та же ссылка на образ должна резолвиться и у containerd на узлах kind, и у
  Kyverno (под в кластере), и у cosign на хосте. Схема kind «local registry» (контейнер `kind-registry` в сети
  `kind`, `localhost:5001` с хоста) даёт разные имена хоста и пода; строитель выбирает имя, которое работает везде
  (например, отдельный хост + зеркало containerd + переписывание в CoreDNS), и первым шагом e2e доказывает, что
  Kyverno видит подпись. Registry по HTTP → в политике `allowInsecureRegistry` только для него.
- Cosign `hashivault://` использует API Vault Transit; OpenBao совместим — **тоже гейт**: подпись и проверка
  `cosign verify --key hashivault://…` на стенде до политик.
- Плагин/версии фиксируются по `helm search`/релизам на момент задачи 1 (как в 20).
- Keycloak: realm 21 — отдельный (`hephaestus-21`), чтобы не конфликтовать с 07 в профиле full; redirect URI —
  хост 21 (http и https).

## Подходы (выбран 1)

1. **Локальный registry + ключ в OpenBao Transit + keyless для GHCR (выбран).** Подпись и проверка работают
   локально и в CI e2e без публикации; ключ не покидает хранилище; keyless добавляет современный путь для main.
   Плата: свой registry и связка имён, на шаг больше в развёртывании.
2. Только keyless из CI: подписаны только образы GHCR, публикация нужна на каждый PR, локальный цикл зависит от CI
   и интернета, OpenBao к подписи не относится.
3. Пара ключей Cosign в GitHub secret / файле: проще всего, но это антипаттерн, который 21 должен показать.

## Платформа

- Новые компоненты (флаги в `platform/apps/values.yaml`): `certManager`, `externalSecrets`, `openbao`, `kyverno`,
  `supplyChainSecrets` (Application подпроекта, выключен в профилях, как `progressiveDelivery` в `delivery`).
- Новый профиль `supply-chain`: argocd, gateway, cnpg, keycloak, certManager, externalSecrets, openbao, kyverno.
  В `full` — включить компоненты (кроме Application 21 — отдельным PR после публикации, как 19/20).
- Kyverno: Audit-политики кластерного уровня — часть компонента; Enforce-политики 21 — в манифестах 21.
- Registry: контейнер рядом с kind создаёт `platform/bootstrap.sh` (как кластер) или отдельный скрипт 21 —
  решение строителя, но CI и ноутбук идут одним путём.

## Поток секретов (пример)

```
bao kv put secret/hephaestus-21/oauth2 ordering=… shop-gateway=… inventory=…
   └─ ExternalSecret oauth2-clients (hephaestus-21) ──> Secret oauth2-clients ──> env Ordering, Gateway
   └─ ExternalSecret realm-secrets (keycloak)       ──> Secret ──> KeycloakRealmImport placeholders
ESO ── Kubernetes auth (SA external-secrets) ──> OpenBao policy: read secret/data/hephaestus-21/*
cosign ── VAULT_ADDR/VAULT_TOKEN (политика: transit sign/verify ключа cosign-21) ──> transit/keys/cosign-21
```

Пароли БД: CNPG создаёт их сам (`*-db-app`), в OpenBao не переносим (решение агента: показывать ESO на секретах,
которых иначе не было бы где взять; CNPG — уже генерация в кластере). Root token и ключ распечатки OpenBao — в
Secret `openbao-init` в namespace `openbao`, скрипты читают его через kubectl и никогда не печатают.

## Решения после проверки строителем (решения агента)

1. **Чужие образы в `hephaestus-21`** (CNPG/PostgreSQL, curl-пробы, k6): `verifyImages` (подпись + аттестации)
   применяется только к образам наших репозиториев (`<registry>/hephaestus/supply-*`, `ghcr.io/cucumber405d/hephaestus/supply-*`);
   для всех остальных образов в namespace — отдельное правило Enforce «только из списка разрешённых registry/
   репозиториев» (`ghcr.io/cloudnative-pg/*`, `docker.io/curlimages/*`, `docker.io/grafana/k6*`, …). Таблица
   учений различает «отклонён: нет подписи» и «отклонён: registry не разрешён».
2. **Ротация и Keycloak:** импорт realm одноразовый. Ротация меняет secret клиента `ordering` в двух местах, как
   в жизни: запись в OpenBao и Keycloak Admin API (скрипт ротации, `kcadm`/REST) — в этом порядке; учение меряет
   окно, когда Ordering ещё со старым секретом (ошибки client credentials), и время до первой успешной работы с
   новым. Placeholders импорта нужны для первого создания realm на новом кластере.
3. **Открытый ключ в политике:** ключ Transit новый на каждом кластере, поэтому политика в Git ссылается не на
   значение, а на Secret: attestor `keys.secret` (Kyverno читает открытый ключ из Secret `cosign-21-pub` в namespace
   `kyverno`). Secret создаёт скрипт после генерации ключа в OpenBao (`bao read transit/keys/cosign-21` →
   PEM). Если Kyverno окажется способен проверять через `kms: hashivault://` — это вариант для learning-notes, не
   основной путь.
4. **«Нет CRITICAL»:** Trivy с `--ignore-unfixed` (CRITICAL, у которых есть исправление); базовый образ Jib
   «хороших» образов закреплён по digest; политика проверяет `CRITICAL с fix == 0` в аттестации и что аттестация
   подписана тем же ключом; возраст скана не проверяется (упомянуть в ADR как следующий шаг). Уязвимый образ
   учения — старый базовый образ с известными исправленными CRITICAL.
5. **Keyless-путь:** `publish-image.yml` для образов 21 на main подписывает keyless и прикладывает те же две
   аттестации (SBOM, Trivy), тоже keyless. Политика — два правила (по одному на корень доверия) с одинаковыми
   требованиями к аттестациям. В e2e работает путь с ключом; keyless проверяется после включения Application 21 в
   `full` (отдельный PR, образы из GHCR) — тогда же учение «keyless-образ допущен».
6. **Audit по кластеру:** исключены `kube-system`, `kyverno`, `argocd`, `cnpg-system`, `keycloak`, `openbao`,
   `external-secrets`, `cert-manager`, `envoy-gateway-system`, `istio-system`, `monitoring`; Audit-политики —
   `failurePolicy: Ignore`; Enforce-политики 21 — `failurePolicy: Fail` с `namespaceSelector` только на
   `hephaestus-21` (падение Kyverno блокирует только 21).
7. **Init/unseal OpenBao:** идемпотентный скрипт 21 (`scripts/openbao-init.sh`): init, если не инициализирован
   (ключ распечатки и root token → Secret `openbao-init`), unseal, если запечатан, затем включение KV v2, Transit,
   Kubernetes auth, политик и ролей. Его вызывают `deploy-local.sh` и шаг CI; после перезапуска ноутбука —
   тот же скрипт (документировано в start.md). Argo CD ставит только чарт OpenBao.
8. **HTTPS:** отдельный listener `https` (443, hostname `secure-shop-21.localtest.me`) на платформенном Gateway —
   существующий HTTP-listener не меняется, остальные профили не затронуты (сертификат — в namespace 21 +
   ReferenceGrant). В kind-конфиг добавляется проброс 443 (нужен новый кластер; в CI кластер всегда новый). На уже
   поднятом кластере e2e проверяет HTTPS изнутри (curl-под с нашим CA → Service Envoy), с хоста — через
   port-forward (start.md).

## Что оставлено строителю

- Механизм подхвата ротированного секрета подами (аннотация с хэшем, Stakater Reloader или `restartAt`-аналог
  Deployment) — выбрать и обосновать; учение меряет время.
- Как именно строится уязвимый образ для учения (старый базовый образ Jib `from.image`, например JRE с известными
  CRITICAL) — так, чтобы Trivy стабильно находил CRITICAL.
- Генерация SBOM: CycloneDX Maven plugin (SBOM зависимостей, из сборки) или Trivy/Syft по образу (SBOM образа) —
  выбрать один как аттестацию, второй упомянуть; решение и разница — в learning-notes.
- Имена/пути политик Kyverno, формат PolicyReport в отчёте учений, точные версии чартов.

## Проверка успеха

- e2e на kind (CI и ноутбук): API 07 через ingress по HTTPS с нашим CA; секреты пришли из OpenBao (Secret создан
  ESO, в Git ничего); Keycloak выдаёт токен клиенту `ordering` с секретом из OpenBao; подписанный образ допущен;
  неподписанный, чужой подписи и с CRITICAL — отклонены API-сервером с сообщением Kyverno; Audit в соседнем
  namespace даёт PolicyReport, но не блокирует.
- Учения: время ротации до работы с новым секретом, время продления сертификата, таблица отказов допуска.
- ADR-0029/0030, learning-notes с цифрами (n=1), вопросы в учебник.
