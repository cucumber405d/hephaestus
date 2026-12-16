# 27 — запуск

## Что нужно

Docker, kind, kubectl, helm, python3. **Node на Windows не нужен:** все шаги Node идут в контейнере `node:24`
(`yarn install` на Windows вызывает `node-gyp`, тот — `python`, а Windows открывает окно установки Python и ждёт).

## Без кластера

```bash
27-backstage/scripts/test/catalog-check.sh       # каталог против каталогов репо → CATALOG OK
27-backstage/scripts/build-image.sh              # ~5-15 мин → образ hephaestus/backstage:local
27-backstage/scripts/smoke-image.sh              # образ + временный PostgreSQL → SMOKE OK
```

## kind: портал

```bash
platform/down.sh
platform/bootstrap.sh backstage <ветка>          # ~15-20 мин: платформа, Crossplane и API 25, портал
kind load docker-image hephaestus/backstage:local --name hephaestus
27-backstage/scripts/e2e.sh                       # → E2E OK
```

Портал: http://backstage.localtest.me (вход guest). Если браузер не находит хост (`DNS_PROBE_FINISHED_NXDOMAIN`) —
защита от DNS rebinding роутера: в FRITZ!Box «Heimnetz → Netzwerk → Netzwerkeinstellungen → Erweiterte → DNS-Rebind-
Schutz» добавить **полные** имена (`backstage.localtest.me`, `<приложение>.backstage.localtest.me`), либо файл hosts.

## Golden path руками

1. Токен GitHub для pull request'ов (fine-grained, только этот репозиторий, Contents + Pull requests: read/write) —
   в кластер без эха:
   ```bash
   read -rs -p "GitHub token: " GITHUB_TOKEN; echo; kubectl -n backstage create secret generic backstage-github \
     --from-literal=token="$GITHUB_TOKEN" --dry-run=client -o yaml | kubectl apply -f - && unset GITHUB_TOKEN \
     && kubectl -n backstage rollout restart deploy/backstage
   ```
2. Портал → **Create** → «Новое приложение на платформе» → имя, размер базы → ссылка на PR.
3. Merge PR в ветку, за которой следит кластер (после merge 27 — `main`).
4. Через ~3 мин: `kubectl -n hephaestus-27 get apps.platform.hephaestus.ibikus.de,cluster.postgresql.cnpg.io,deployment`,
   приложение на `http://<имя>.backstage.localtest.me`, в каталоге портала — компонент с подами (вкладка Kubernetes).
