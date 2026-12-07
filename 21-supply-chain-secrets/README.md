# 21-supply-chain-secrets — что именно запущено в кластере и чем оно пользуется

Сервисы 07 (Gateway как BFF → Ordering → Inventory, Keycloak) без изменения кода, но:
- **цепочка поставки:** каждый образ собран Jib, к нему приложены **SBOM CycloneDX** и **отчёт Trivy**, и всё
  подписано **cosign** ключом, который не покидает **OpenBao Transit**; записи — в публичном журнале **Rekor**;
- **допуск:** **Kyverno** в namespace 21 пускает только наши подписанные образы с подписанными аттестациями и без
  исправимых CRITICAL, остальное — только из короткого списка registry;
- **секреты:** в Git нет ни одного — client secrets и пароли тестовых пользователей лежат в **OpenBao**, в кластер
  их доставляет **External Secrets**, в Keycloak — placeholders импорта realm;
- **TLS:** **cert-manager** выпускает и продлевает сертификат для HTTPS-входа 21.

| Что показано | Как проверено |
|---|---|
| Подпись ключом в OpenBao Transit (`hashivault://cosign-21`) и проверка открытым ключом | cosign: подпись и обе аттестации с записью в Rekor; Kyverno допускает |
| Отказ при допуске | без подписи, чужой ключ, 15 исправимых CRITICAL, чужой registry, тег, переставленный после подписи, неподписанный init-контейнер, `kubectl debug` с чужим или неподписанным образом — API-сервер отказывает с сообщением политики; подписанный образ по тегу допускается с его digest |
| Audit вне 21 | неподписанный образ рядом допущен, в PolicyReport — fail |
| Секреты из OpenBao | Ordering получает токен у Keycloak, alice входит с паролем из OpenBao и делает заказ |
| Ротация секрета | OpenBao → Keycloak 2 с → Secret 9 с → Ordering 31 с, 0 ошибок из 242 запросов |
| Продление сертификата | новый сертификат сразу, Envoy отдаёт его через 3 с |

Главные выводы (цифры — в [learning-notes](docs/learning-notes.md), n=1 с ноутбука):
- **Ключ подписи не обязан лежать в файле:** cosign подписывает через Transit, закрытый ключ OpenBao не отдаёт;
  CI подписывает keyless (короткий сертификат Fulcio на OIDC-личность workflow) — ключа нет вовсе.
- **«cosign проверяет» ≠ «кластер допускает»:** Kyverno 1.20 не умеет проверять аттестации с ключом без записи в
  журнале прозрачности (открытый баг) — пришлось писать в публичный Rekor. Плюс воспроизводимые сборки Jib давали
  тот же digest, и старые аттестации без записи валили проверку новых.
- **Ротация без простоя** — заслуга кэша токена в Ordering: старые поды работают с уже выданным токеном, новые
  читают новый секрет; Keycloak обновлён раньше, чем поды перезапущены.

| Что | Где |
|---|---|
| Сборка, SBOM, скан, подпись | `scripts/supply.sh`, `base-image.txt` |
| Политики допуска | `k8s/policy/`, `platform/components/kyverno-audit/` |
| Секреты | `platform/apps/templates/openbao.yaml` (static seal, self-init), `platform/components/openbao-seal/`, `k8s/secrets/` (посев PushSecret), `k8s/keycloak/`, `scripts/openbao-pubkey.sh` |
| TLS | `k8s/tls/` |
| Платформа | `platform/apps/templates/{cert-manager,external-secrets,openbao,kyverno}.yaml`, профиль `supply-chain`, `platform/registry.sh` |
| Проверки и учения | `scripts/e2e.sh`, `scripts/drill.sh`, `scripts/test/` |
| Решения | [ADR-0029](../docs/adr/0029-signed-images-admission.md), [ADR-0030](../docs/adr/0030-secrets-openbao-external-secrets.md) |

**Документы:** [start](docs/start.md) — команды; [architecture](docs/architecture.md) — как устроено;
[learning-notes](docs/learning-notes.md) — числа, ловушки, выводы.
