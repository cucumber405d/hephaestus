# Start

## Требования

- JDK 25 (Temurin): `winget install EclipseAdoptium.Temurin.25.JDK`; проверить `java --version`
- Docker (Desktop или Podman) — для Testcontainers в `*IT`-тестах
- Maven ставить не нужно — используется Maven Wrapper (`mvnw` / `mvnw.cmd`), зафиксирован Maven 3.10.0 (сознательно новее 3.9.x из плана)
- Windows: если git предупреждает о CRLF/LF — `git add --renormalize .`
- `.mvn/maven.config` — флаги, которые Maven берёт для каждой сборки (локально и в CI). Там повторы запросов к Maven
  Central при `429 Too Many Requests` (и 502/503/504): Maven 3.10 (Resolver 2) повторяет и сам — 3 раза с паузой от
  5 с, а Central ограничивает GitHub-раннеры так, что этого не хватает. У нас 5 повторов с паузой от 10 с, пауза
  растёт с каждым повтором (не выше 5 минут), заголовок `Retry-After` сервера имеет приоритет. Ключи —
  `aether.transport.http.retryHandler.*`, https://maven.apache.org/resolver/configuration.html

## Команды

```powershell
# Проверка корневого parent POM
.\mvnw.cmd -N validate

# Сборка и тесты одного подпроекта (без кластера)
.\mvnw.cmd -f <subproject>/pom.xml verify          # PowerShell
./mvnw -f <subproject>/pom.xml verify              # WSL / bash

# Локальные backing services подпроекта
docker compose -f <subproject>/compose.yaml up -d

# Реестр ADR и архитектурная модель (Git Bash; для модели нужен Docker)
docs/adr/scripts/check.sh
docs/architecture/scripts/check.sh

# Проверить новые версии Boot и плагинов
.\mvnw.cmd -N versions:display-parent-updates versions:display-property-updates
```

Команды платформы (`platform/`) появятся в подпроекте 05.
