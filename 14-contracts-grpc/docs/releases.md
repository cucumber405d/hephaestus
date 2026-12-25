# Выпуски контракта

Контракт (`contracts/`) — единственная часть 14, у которой есть версия для других. Сервисы разворачивают по коммиту.

## Как выходит новая версия

1. PR меняет `contracts/`, заголовок — Conventional Commit: `feat(14): …` или `fix(14): …`. Ломающее изменение — `feat(14)!: …`.
2. После слияния workflow `contracts-release` открывает или обновляет PR «release contracts x.y.z»: changelog и новая версия в
   семи файлах.
3. Проверки PR, который открыл workflow, сами не начинаются: их запуск одобряет человек с правом записи. CI зелёный — сливают.
4. Слияние создаёт тег `contracts-vx.y.z`, релиз и JAR в GitHub Packages.

Прошлая версия не меняется никогда: GitHub Packages не принимает вторую публикацию того же номера.

## Первый выпуск

В `.release-please-manifest.json` уже стоит 1.2.0, и release-please предложит только следующую версию. Саму 1.2.0, с которой
всё началось, выпускают руками, один раз и до первого `feat` или `fix` в `contracts/`:

```bash
gh release create contracts-v1.2.0 --target main --title "contracts 1.2.0" \
  --notes "Первый выпуск: котировка по gRPC, события Avro, AsyncAPI."
```

Нужно ещё разрешение для workflow открывать PR: `repository/` (OpenTofu) или *Settings → Actions → General → Allow GitHub
Actions to create and approve pull requests*.

## Подключить из другого репозитория

GitHub Packages просит токен даже для открытых пакетов: `read:packages` в `~/.m2/settings.xml`, сервер `github`.

```xml
<repository>
    <id>github</id>
    <url>https://maven.pkg.github.com/cucumber405d/hephaestus</url>
</repository>
```

```xml
<dependency>
    <groupId>de.ibikus.appa.hephaestus</groupId>
    <artifactId>contracts-grpc-contracts</artifactId>
    <version>1.2.0</version>
</dependency>
```

## Проверки

```bash
14-contracts-grpc/scripts/check-version.sh              # семь файлов, одна версия
14-contracts-grpc/scripts/test/published-contract.sh    # что получит посторонний: POM без родителя, полный JAR
```
