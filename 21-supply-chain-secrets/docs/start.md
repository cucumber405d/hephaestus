# 21 — запуск

## Что нужно

JDK 25, Docker, kind, kubectl, helm (bootstrap платформы), curl, python3 с PyYAML, openssl. cosign, Trivy, kyverno
CLI и bao не ставятся: скрипты запускают их в контейнерах. Профиль — `supply-chain` (вход, CNPG, Keycloak,
cert-manager, External Secrets, OpenBao, Kyverno), он же в CI. Нужен интернет: Trivy качает базу уязвимостей,
cosign пишет в Rekor, Kyverno проверяет по нему.

## На kind

```bash
platform/bootstrap.sh supply-chain <git-ревизия>        # Argo CD ставит компоненты (ревизия должна быть на GitHub)
21-supply-chain-secrets/scripts/deploy-local.sh          # registry, OpenBao, 3 образа через цепочку, манифесты
21-supply-chain-secrets/scripts/e2e.sh                   # ~10 минут при первом запуске (варианты образов)
```

`deploy-local.sh` сам вызывает `platform/registry.sh` (registry `localhost:5001` = `kind-registry:5000`) и
`scripts/openbao-init.sh`. **После перезапуска ноутбука** OpenBao поднимается запечатанным: снова
`scripts/openbao-init.sh` (он идемпотентен). `SKIP_BUILD=true` — без пересборки образов.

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

Ключ и секреты: открытый ключ — `target/cosign-21.pub` и ConfigMap `kyverno/cosign-21-pub`; root token и ключ
распечатки OpenBao — Secret `openbao/openbao-init` (учебное упрощение; скрипты их не печатают). Проверка, что
секрет не попал в вывод: `scripts/test/no-secrets-in-output.sh <файлы>`.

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
