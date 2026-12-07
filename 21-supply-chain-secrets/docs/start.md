# 21 — запуск

## Что нужно

JDK 25, Docker, kind, kubectl, helm (bootstrap платформы), curl, python3 с PyYAML, openssl. cosign, Trivy, kyverno
CLI и bao не ставятся: скрипты запускают их в контейнерах. Профиль — `supply-chain` (вход, CNPG, Keycloak,
cert-manager, External Secrets, OpenBao, Kyverno), он же в CI. Нужен интернет: Trivy качает базу уязвимостей,
cosign пишет в Rekor, Kyverno проверяет по нему.

## В профиле full (Argo CD)

```bash
platform/bootstrap.sh full                                   # ~30–40 минут на новом кластере, 8–10+ ГБ
kubectl -n argocd get applications                           # supply-chain-secrets Synced/Healthy
curl --resolve secure-shop-21.localtest.me:80:127.0.0.1 http://secure-shop-21.localtest.me/actuator/health/readiness
```

Argo CD ставит 21 целиком: образы из GHCR (подписаны keyless на main, тег `sha-<коммит>` в
`k8s/kustomization.yaml`), посев секретов в OpenBao, ExternalSecret'ы, realm, TLS. Ни одной ручной команды; после
перезапуска ноутбука OpenBao распечатывается сам. Учения и e2e — по-прежнему в профиле `supply-chain` с
`deploy-local.sh` (локальный registry, ключ в OpenBao).

## На kind

```bash
platform/bootstrap.sh supply-chain <git-ревизия>        # Argo CD ставит компоненты (ревизия должна быть на GitHub)
21-supply-chain-secrets/scripts/deploy-local.sh          # registry, OpenBao, 3 образа через цепочку, манифесты
21-supply-chain-secrets/scripts/e2e.sh                   # ~10 минут при первом запуске (варианты образов)
```

`deploy-local.sh` сам вызывает `platform/registry.sh` (registry `localhost:5001` = `kind-registry:5000`) и
`scripts/openbao-pubkey.sh` (открытый ключ `cosign-21` для Kyverno). OpenBao ничего не требует: он сам
распечатывается ключом из Secret `openbao/openbao-seal` (static seal) и при первом старте сам настраивается
(self-initialization: KV, Transit, Kubernetes auth, роли 21); начальные секреты 21 кладут в него `PushSecret`
(генератор `Password`). **После перезапуска ноутбука** — ничего делать не нужно. `SKIP_BUILD=true` — без пересборки
образов.

HTTPS с хоста — только на кластере, созданном с текущим `platform/kind/cluster.yaml` (проброс 443):

```bash
curl --resolve secure-shop-21.localtest.me:443:127.0.0.1 --cacert 21-supply-chain-secrets/target/hephaestus-21-ca.crt \
  https://secure-shop-21.localtest.me/actuator/health/readiness
```

На старом кластере: `kubectl -n envoy-gateway-system port-forward svc/<envoy-hephaestus-21-supply-21-…> 8443:443`.

## Руками

```bash
cd 21-supply-chain-secrets
scripts/supply.sh ordering                     # сборка -> SBOM -> Trivy -> attest -> sign; строка в target/supply/images.txt
scripts/supply.sh ordering --unsigned          # варианты для отказов: --foreign-key, --vulnerable
scripts/supply.sh --pin-base                   # обновить закреплённый digest JRE (base-image.txt)
kubectl -n hephaestus-21 run x --image=<ref> --restart=Never --dry-run=server   # что скажет допуск, без пода
kubectl get policyreports -A                   # Audit вне 21
kubectl -n hephaestus-21 get externalsecret,secretstore,certificate
```

Ключ и секреты: открытый ключ — `target/cosign-21.pub` и ConfigMap `kyverno/cosign-21-pub`. Root token нет нигде:
self-initialization отзывает его сразу после настройки. Скрипты входят в OpenBao токеном ServiceAccount
(`kubectl create token` → роль Kubernetes auth: `openbao-operator-21` для учений и e2e, `cosign-21` для подписи) и
отзывают токены при выходе. Проверка, что секрет не попал в вывод: `scripts/test/no-secrets-in-output.sh <файлы>`.

## Ключ печати OpenBao

Secret `openbao/openbao-seal` (32 байта) создаёт один раз External Secrets (компонент платформы `openbao-seal`,
`refreshPolicy: CreatedOnce`); Argo CD его не удаляет и не пересоздаёт. **Потеря этого Secret — потеря хранилища:**
новый ключ не расшифрует старые данные, OpenBao остаётся запечатанным (скрипты пишут «sealed … openbao-seal»,
ExternalSecret'ы не Ready). Самовосстановления нет намеренно. На стенде данные случайные — хранилище создаётся
заново:

```bash
# новый ключ: ExternalSecret и Secret ключа удаляются (Secret защищён от перезаписи — immutable), Argo CD
# (selfHeal) создаёт ExternalSecret снова, генератор делает новый ключ
kubectl -n openbao delete externalsecret openbao-seal; kubectl -n openbao delete secret openbao-seal --ignore-not-found
# новое хранилище: OpenBao сам настроится с новым ключом
kubectl -n openbao delete pvc data-openbao-0 --wait=false; kubectl -n openbao delete pod openbao-0
# посев сразу, а не через час (refreshInterval PushSecret)
kubectl -n hephaestus-21 annotate pushsecret --all force-sync="$(date +%s)" --overwrite
# Keycloak держит realm со старыми секретами — импортировать заново: удалить realm hephaestus-21 (консоль
# Keycloak) и
kubectl -n keycloak delete keycloakrealmimport hephaestus-21      # Argo CD / deploy-local.sh создадут снова
```

Проще и надёжнее на стенде — новый кластер (`kind delete cluster --name hephaestus`, затем bootstrap).

## Миграция кластера со старым OpenBao (до декларативного)

Кластер профиля `full`, где OpenBao был, но **не инициализирован** (21 там не запускали): ничего делать не нужно —
Argo CD обновит StatefulSet, под заменится (`updateStrategyType: RollingUpdate`) и сам настроится. Если под всё же
остался старым: `kubectl -n openbao delete pod openbao-0`.

Кластер, где OpenBao инициализировал `openbao-init.sh` (Shamir, Secret `openbao/openbao-init`), на новую
конфигурацию не переводится: self-initialization выполняется только на пустом хранилище, а realm Keycloak
импортирован со старыми секретами. Путь — новый кластер: `kind delete cluster --name hephaestus`, затем
`platform/bootstrap.sh supply-chain` (или `full`) и `deploy-local.sh`. Так же — любое изменение ролей и политик в
self-init (`platform/apps/templates/openbao.yaml`): они применяются только к новому хранилищу.

## Учения

```bash
21-supply-chain-secrets/scripts/drill.sh all           # ~5 минут: допуск, ротация секрета Ordering, продление сертификата
```

Результаты — `21-supply-chain-secrets/target/drills/<время>/results.md`.

## Проверки без кластера

```bash
21-supply-chain-secrets/scripts/test/manifests-check.sh   # рендер: состав, нет Secret, placeholders, Enforce только в 21
21-supply-chain-secrets/scripts/test/policy-test.sh       # kyverno test: список registry
21-supply-chain-secrets/scripts/test/drill-fixture.sh
21-supply-chain-secrets/scripts/test/no-secrets-fixture.sh
```
