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

- OpenBao — один сервер на Raft (не dev-режим: данные переживают рестарт). Init, unseal и настройку делает
  `scripts/openbao-init.sh` через HTTP API: KV v2 `secret/`, Transit с ключом `cosign-21`, Kubernetes auth (роль
  `openbao-reader-21` для ServiceAccount `openbao-reader` в `hephaestus-21` — только чтение секретов клиентов OAuth2
  `secret/data/hephaestus-21/oauth2`; роль `openbao-reader-21-keycloak` для того же ServiceAccount в `keycloak` —
  ещё и пароли тестовых пользователей `…/users`: приложению они не нужны), политика `cosign-21` (sign/verify ключа). Ключ распечатки и root token — Secret
  `openbao/openbao-init`: учебное упрощение, в бою — auto-unseal (KMS/HSM) и Shamir у людей.
- External Secrets раз в 15 с сверяет OpenBao и Secret. Поды читают env при старте: после ротации их
  перезапускают (`drill.sh 2`).
- Keycloak импортирует realm один раз: placeholders нужны для первого создания; дальнейшая смена секрета клиента —
  Admin API (как делает учение ротации).

## TLS

Самоподписанный корень (10 лет, в `cert-manager`) → `ClusterIssuer hephaestus-21-ca` → сертификат
`secure-shop-21.localtest.me` на 1 час с продлением за 50 минут (на стенде — каждые 10 минут, новый ключ каждый
раз). Его отдаёт **свой Gateway 21** (`supply-21`, тот же GatewayClass, свой Envoy с NodePort 30443 = порт 443
хоста): HTTPS-listener на общем Gateway делал бы его Degraded во всех профилях без сертификата 21.
