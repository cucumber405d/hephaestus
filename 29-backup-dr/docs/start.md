# 29 — запуск

## Что нужно

Docker, kind, kubectl, helm, curl, python3. Команды — из корня репозитория, в Git Bash. Argo CD читает GitHub: ветка
должна быть запушена.

## Платформа, хранилище, проверка

```bash
platform/down.sh                                      # если кластер был с другим профилем; удаляет его целиком
platform/bootstrap.sh backup <ветка>                  # Argo CD ставит остальное сам, ~5 мин
29-backup-dr/scripts/s3-up.sh                         # SeaweedFS рядом с кластером, бакет, ключи; можно повторять
kubectl -n argocd get applications                    # дождаться Synced / Healthy
29-backup-dr/scripts/test/archiving.sh                # WAL и базовая копия дошли до хранилища → ARCHIVING OK
```

Каталог: http://backup.localtest.me/api/items

## Учения

```bash
29-backup-dr/scripts/drills.sh 1                      # удалили строки, ~4–5 мин вместе с уборкой
29-backup-dr/scripts/drills.sh 2                      # потеряли базу, ~5–6 мин
29-backup-dr/scripts/drills.sh 3                      # УДАЛЯЕТ кластер kind «hephaestus» и поднимает заново, ~10 мин
29-backup-dr/scripts/drills.sh all                    # все три, ~18 мин
```

После учения, ошибки или Ctrl+C скрипт сам возвращает состояние из Git. Если его убили (`kill -9`, закрыли окно),
уберёт следующий запуск или команда `drills.sh reset`.

## Остальные проверки

```bash
29-backup-dr/scripts/test/s3-reachable.sh             # под видит хранилище, без ключей оно не пускает
29-backup-dr/scripts/test/restore-failures.sh         # невозможное восстановление объясняет причину
29-backup-dr/scripts/test/argocd-pause.sh             # пауза Argo CD держится, потом выполняется полная синхронизация
29-backup-dr/scripts/test/platform-render-check.sh    # профиль backup, без кластера
```

## Если архивация не работает

`Expected empty archive` в логе контейнера `plugin-barman-cloud`: кластер новый, а в бакете лежит архив прежней базы.
Команда переносит его в `retired/<время>/`, ничего не удаляя:

```bash
29-backup-dr/scripts/drills.sh new-archive
```

## Убрать хранилище совсем

Удаляет **все бэкапы** и ключи:

```bash
docker compose -f 29-backup-dr/compose.yaml down
docker volume rm hephaestus-29-s3 hephaestus-29-s3-config
```
