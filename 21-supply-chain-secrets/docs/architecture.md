# 21 — архитектура

## Две половины

```
сборка (ноутбук / CI)                                         кластер
──────────────────────                                        ───────────────────────────────────────────
Jib ──push──> registry (localhost:5001 = kind-registry:5000) <── узлы kind тянут образ по digest
  │                         ▲   .sig / .att рядом с образом      ▲
  ▼                         │                                   │ Kyverno (ImageValidatingPolicy) при допуске:
Trivy: SBOM CycloneDX       │                                   │   подпись ключом cosign-21, SBOM, отчёт Trivy
       отчёт уязвимостей ───┤ cosign attest / sign              │   без исправимых CRITICAL, запись в Rekor
                            │   ключ: hashivault://cosign-21 ───┼──> OpenBao Transit (подписывает, ключ не отдаёт)
                            └── запись в Rekor (публичный)      │   открытый ключ -> ConfigMap kyverno/cosign-21-pub
                                                                │
OpenBao KV  secret/hephaestus-21/{oauth2,users} ──> External Secrets (Kubernetes auth)
                                                     ├─> Secret oauth2-clients ──> env Gateway, Ordering
                                                     └─> Secret realm-21-secrets ──> KeycloakRealmImport placeholders
cert-manager: selfsigned -> корень 21 -> ClusterIssuer hephaestus-21-ca -> сертификат secure-shop-21 (1 ч)
              ──> Gateway supply-21 (свой Envoy, 443)          HTTP — общий Gateway платформы
```

## Цепочка поставки (`scripts/supply.sh`)

1. **Jib** собирает модуль 07 поверх JRE, закреплённого по digest (`base-image.txt`), и пушит в локальный
   registry. Метка `hephaestus.build=<tag>` даёт каждой сборке свой digest (Jib воспроизводим: без метки
   пересборка совпадала бы с прошлой, и подписи копились бы на одном digest).
2. **Trivy** по образу в registry: SBOM CycloneDX (`--format cyclonedx`) и отчёт уязвимостей
   (`--format cosign-vuln --ignore-unfixed` — только те, у которых есть исправление).
3. **cosign attest** (типы `cyclonedx`, `vuln`) и **cosign sign** ключом `hashivault://cosign-21`: cosign
   отправляет хэш в OpenBao Transit, получает подпись; закрытый ключ не покидает OpenBao. Каждая подпись и
   аттестация — запись в публичном Rekor.
4. На main то же делает CI, но **keyless**: Fulcio выдаёт сертификат на 10 минут для OIDC-личности workflow
   (`https://github.com/cucumber405d/hephaestus/.github/workflows/…@refs/heads/main`), закрытого ключа нет вообще.

## Допуск (Kyverno 1.20, CEL)

Kyverno 1.20 принимает только CEL-типы `policies.kyverno.io`; `ClusterPolicy verifyImages` больше не создаётся.

| Политика | Где | Что |
|---|---|---|
| `supply-21-signed-images-key` | Enforce, `hephaestus-21` | образы `kind-registry:5000/hephaestus/supply-*`: подпись ключом cosign-21, подписанные аттестации SBOM и Trivy, в отчёте нет CRITICAL; tag → digest |
| `supply-21-signed-images-keyless` | Enforce, `hephaestus-21` | образы GHCR `supply-*`: то же, подписант — workflow этого репозитория на main |
| `supply-21-allowed-registries` | Enforce, `hephaestus-21` | все прочие образы — только PostgreSQL/CNPG, curl, k6 |
| `audit-supply-images` | Audit, весь кластер кроме системных | образы 21 вне 21: подпись — в PolicyReport, без отказа |

Enforce — `failurePolicy: Fail` только с namespaceSelector 21; Audit — `failurePolicy: Ignore`, системные
namespace исключены: падение Kyverno не останавливает соседей.

## Секреты

- OpenBao — один сервер на Raft (не dev-режим: данные переживают рестарт), **декларативный**: `seal "static"`
  распечатывает его при каждом старте ключом из Secret `openbao-seal` (его один раз делает генератор External
  Secrets, компонент `openbao-seal`), **self-initialization** в конфиге чарта при первом старте создаёт KV v2
  `secret/`, Transit с ключом `cosign-21`, Kubernetes auth и роли; root token отзывается сразу.
  Роли (ServiceAccount → роль → право):

  | ServiceAccount (namespace) | роль | может |
  |---|---|---|
  | `openbao-reader` (`hephaestus-21`) | `openbao-reader-21` | читать `secret/data/hephaestus-21/oauth2` |
  | `openbao-reader` (`keycloak`) | `openbao-reader-21-keycloak` | ещё и `…/users` (пароли тестовых пользователей) |
  | `openbao-seeder` (`hephaestus-21`) | `openbao-seeder-21` | писать `…/hephaestus-21/*` и метаданные (PushSecret) |
  | `openbao-operator` (`hephaestus-21`) | `openbao-operator-21` | читать/писать KV 21, читать открытый ключ `cosign-21` (скрипты) |
  | `cosign-signer` (`hephaestus-21`) | `cosign-21` | подписывать ключом `cosign-21` (`supply.sh`) |

- Начальные секреты: шесть `PushSecret` с генератором `Password` (волна `-1`) пишут client secrets и пароли в
  OpenBao, **только если их там нет** (`IfNotExists`). Остаточная ширина роли посева: право `update` на
  `secret/metadata/hephaestus-21/*` нужно провайдеру Vault для `custom_metadata`, но позволяет менять и настройки версий
  KV (`max_versions`, `delete_version_after`) путей 21: ротация из учения 2 не перезаписывается; при удалении 21 из
  OpenBao ничего не удаляется (`deletionPolicy: None`). Self-init выполняется один раз — изменение ролей требует
  нового хранилища (`docs/start.md`).
- External Secrets раз в 15 с сверяет OpenBao и Secret. Поды читают env при старте: после ротации их
  перезапускают (`drill.sh 2`).
- Keycloak импортирует realm один раз: placeholders нужны для первого создания; дальнейшая смена секрета клиента —
  Admin API (как делает учение ротации).

## TLS

Самоподписанный корень (10 лет, в `cert-manager`) → `ClusterIssuer hephaestus-21-ca` → сертификат
`secure-shop-21.localtest.me` на 1 час с продлением за 50 минут (на стенде — каждые 10 минут, новый ключ каждый
раз). Его отдаёт **свой Gateway 21** (`supply-21`, тот же GatewayClass, свой Envoy с NodePort 30443 = порт 443
хоста): HTTPS-listener на общем Gateway делал бы его Degraded во всех профилях без сертификата 21.
