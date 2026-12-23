# 30-polyglot-persistence Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Три сервиса показывают запуском, какое хранилище под какую задачу брать и когда хватает одного PostgreSQL.

**Architecture:** `catalog` держит карточки изделий за портом `CardStore` с двумя адаптерами (PostgreSQL + JSONB, MongoDB). Debezium читает таблицу `item` и через сжимаемый топик Kafka питает `search` (OpenSearch). `basket` живёт в Valkey. Всё в Docker Compose с профилями; два поединка и четыре учения дают цифры для статьи 2.6.8.

**Tech Stack:** Java 25, Spring Boot 4.1.3, Spring Data MongoDB / Redis, Spring Data OpenSearch 3.1, Spring Kafka, Flyway, Debezium 3.7.0.Final, Testcontainers, Cucumber (28), k6, Docker Compose.

**Spec:** `30-polyglot-persistence/docs/superpowers/specs/2026-12-23-30-polyglot-persistence-design.md`

## Global Constraints

- Ветка `feat/30-polyglot-persistence`; дизайн и план мержатся вместе с кодом. Component в каталоге портала — в задаче 1.
- Пакеты `de.ibikus.appa.hephaestus.polyglot.{catalog,basket,search}`; гексагональная структура как в 02, ArchUnit её проверяет.
- Код, YAML, скрипты — английский; `docs/` — русский; impact-файл в каждом коммите; автор коммитов — noreply.
- Maven собирает Dmitry или CI. Скрипты: `set -euo pipefail`, Git Bash и Linux, `100755` в git (кроме `lib.sh`), ShellCheck 0.9–0.11 чистый.
- Compose-проект `hephaestus-30`, профили `cards`, `basket`, `search`, `all`; порты: catalog 18300, basket 18301, search 18302, Connect 18303. У каждого контейнера `mem_limit`, сумма ≤ 6,5 ГБ.
- Образы: `postgres:17`, `mongo:9.0` (точный патч при сборке), `valkey/valkey:9.2.2`, `opensearchproject/opensearch:3.10.1`, `apache/kafka:4.2.2`, `quay.io/debezium/connect:3.7.0.Final`.
- Правило победы в поединке: хранилище умеет нужное нашим запросам, чего PostgreSQL не умеет без сторонних расширений, **или** его p95 не менее чем в 3 раза лучше. `pg_trgm` входит в поставку PostgreSQL и сторонним не считается.
- Поединки — 100 000 изделий, CI — 5 000. Генератор с постоянным зерном, тексты немецкие.

## Review Focus

1. Индекс удалён при работающем `search` — OpenSearch не должен молча создать новый с угаданной схемой. (Задача 5)
2. Число в свойстве после JSONB и BSON: `92.5` остаётся `92.5`, целое не становится дробным. (Задача 2, контрактный тест)
3. Два покупателя меняют одно изделие одновременно — второй получает 412, а не тихую потерю. (Задачи 1 и 2)
4. Количество в корзине уходит ниже нуля или приходит огромным — позиция исчезает, а не становится отрицательной; выше 999 — 400. (Задача 3)
5. Перестройка индекса во время записи в каталог — новые изделия не теряются при переключении. (Задача 5)

---

### Task 1: Каталог на PostgreSQL с JSONB

**Files:** Create `30-polyglot-persistence/pom.xml` (модули `catalog`, `basket`, `search`; здесь — первый), `catalog/pom.xml`, `catalog/src/main/java/**/catalog/{domain,application,adapter}/…`, `catalog/src/main/resources/db/migration/V1__item.sql`, `README.md` (заготовка); Modify `27-backstage/catalog/components.yaml` (Component `30-polyglot-persistence`). Test: `catalog/src/test/java/**/CardStoreContract.java`, `JsonbCardStoreIT.java`, `ItemTest.java`, `ItemsControllerTest.java`, `ArchitectureTest.java`.

**Produces:**

```java
enum Category { WEAPONS, ARMOR, TOOLS }
record Money(BigDecimal amount, String currency) {}
record Attributes(Map<String, Object> values) {}                    // String | BigDecimal
record Item(ItemId id, String name, String description, Category category, Money price, Attributes attributes, long version) {}
record PriceChange(Money price, Instant at) {}
sealed interface AttributeFilter { record Equal(String name, String value) …; record Range(String name, BigDecimal from, BigDecimal to) … }

interface CardStore {
    void create(Item item, Instant at);                                // version 1, пишет и первую запись истории цен
    Optional<Item> find(ItemId id);
    Item changePrice(ItemId id, long expectedVersion, Money price, Instant at);          // изделие + история в одной транзакции
    Item setAttribute(ItemId id, long expectedVersion, String name, Object value);
    void delete(ItemId id);
    List<PriceChange> priceHistory(ItemId id);
    List<Item> findByAttribute(Category category, AttributeFilter filter, int limit);
    String checksum();                                               // "<count>:<hash>", sha-256 от строк "id:version" по id, 12 знаков
}
```

- Обязательные свойства: WEAPONS — `bladeLengthCm` (число > 0), ARMOR — `plates` (целое > 0), TOOLS — `handleWood` (строка). Необязательные: `steel`, `weightKg`, `headWeightG`. Неизвестное свойство — `InvalidValueException`.
- REST: `POST /api/items`, `GET /api/items/{id}` (ETag = версия), `PUT /api/items/{id}/price`, `PUT /api/items/{id}/attributes/{name}` (оба с `If-Match`), `DELETE`, `GET /api/items?category=&attribute=&eq=|from=&to=&limit=`, `GET /api/items/{id}/prices`, `GET /api/items/checksum`. Конфликт версии — 412, нет `If-Match` — 428, неверное значение — 400, как в 02.
- Каждый ответ несёт `X-Store-Time-Us`: микросекунды внутри вызова порта. На нём стоят оба поединка.

- [ ] Step 1: `CardStoreContract` (абстрактный, его наследуют ИТ обоих адаптеров): `createsAndFinds`, `keepsNumbersExact` (`bladeLengthCm` 92.5 → 92.5; `plates` 12 → 12, масштаб 0), `rejectsStaleVersion` (второе изменение со старой версией → `VersionConflictException`, данные первого целы), `priceChangeWritesHistoryAtomically` (сбой записи истории → цена прежняя), `filtersByEqualAndRange`, `checksumChangesWithVersion`. Плюс `ItemTest` на правила свойств.
- [ ] Step 2: `./mvnw -f 30-polyglot-persistence/pom.xml verify` — Expected: FAIL (нет `JsonbCardStore`).
- [ ] Step 3: миграция: `item(id uuid pk, name, description, category, price_amount numeric(12,2), price_currency char(3), attributes jsonb not null, version bigint)`, `price_history(item_id fk on delete cascade, amount, currency, at)`, GIN-индекс `attributes jsonb_path_ops`, индексы по выражению для числовых свойств; `JsonbCardStore` на `JdbcClient`.
- [ ] Step 4: REST, `X-Store-Time-Us`, ArchUnit. Тот же `verify` — Expected: BUILD SUCCESS.
- [ ] Step 5: `27-backstage/scripts/test/catalog-check.sh` — Expected: `CATALOG OK`. Commit + impact.

### Task 2: Каталог на MongoDB

**Files:** Create `catalog/src/main/java/**/adapter/out/mongo/{MongoCardStore,MongoSchemaSetup}.java`, `catalog/src/main/resources/mongo/item-schema.json`; Test `MongoCardStoreIT.java`, `StoreModeTest.java`.

**Consumes:** `CardStore`, `CardStoreContract`. **Produces:** `CATALOG_STORE=postgres|mongo` (по умолчанию `postgres`); неизвестное значение останавливает запуск с перечнем допустимых.

- [ ] Step 1: `MongoCardStoreIT extends CardStoreContract` (Testcontainers, replica set) и `databaseRejectsWrongShape` в обоих ИТ: запись в обход сервиса (доспех без `plates`) — MongoDB отвергает по `$jsonSchema`; что делает PostgreSQL, фиксируется тестом (CHECK по категории) — это строка таблицы поединка.
- [ ] Step 2: прогон — Expected: FAIL (нет `MongoCardStore`).
- [ ] Step 3: `MongoCardStore`: один документ на изделие, числа — `Decimal128`, изменения по условию `{_id, version}`, история цен — отдельная коллекция в общей транзакции. `MongoSchemaSetup` создаёт коллекции, `$jsonSchema` и индексы до приёма запросов, повторный запуск ничего не меняет.
- [ ] Step 4: в режиме `mongo` DataSource и Flyway не создаются, в режиме `postgres` — клиент MongoDB; при старте в `mongo` в логе одна строка WARN: поиск не обновляется. `verify` — Expected: BUILD SUCCESS, контракт зелёный на обоих.
- [ ] Step 5: commit + impact.

### Task 3: Корзина на Valkey

**Files:** Create `basket/pom.xml`, `basket/src/main/java/**/basket/…`, `basket/src/main/resources/lua/change-quantity.lua`; Test `ValkeyBasketStoreIT.java`, `BasketControllerTest.java`.

**Produces:** `interface BasketStore { Map<UUID, Integer> change(BasketId id, UUID itemId, int delta); Map<UUID, Integer> find(BasketId id); void delete(BasketId id); }`; REST `POST /api/baskets/{id}/items {itemId, delta}`, `GET`, `DELETE /api/baskets/{id}`; `BASKET_TTL` (30m).

- [ ] Step 1: ИТ: `parallelChangesLoseNothing` (50 потоков по +1 → 50), `readModifyWriteLosesUpdates` (тот же тест на `HGET`+`HSET` из тестового кода → меньше 50; доказывает, что первый тест способен упасть), `quantityBelowZeroRemovesTheItem`, `quantityAbove999IsRejected` (400, корзина прежняя), `everyAccessExtendsTheTtl`, `expiredBasketIsEmpty` (TTL 1 с).
- [ ] Step 2: прогон — Expected: FAIL. Step 3: Lua-скрипт: `HINCRBY`, удаление позиции при ≤ 0, отказ при > 999, `EXPIRE` — одной операцией; ключ `basket:<id>`.
- [ ] Step 4: `verify` — Expected: BUILD SUCCESS. Commit + impact.

### Task 4: Compose, Debezium и поиск

**Files:** Create `compose.yaml`, `connect/{cdc-role.sql,catalog-items.json}`, `scripts/{lib.sh,stack-up.sh,register-connector.sh,e2e.sh}`, `catalog/src/main/resources/db/migration/V2__cdc.sql` (публикация `cdc_items` на `item`), `search/pom.xml`, `search/src/main/java/**/search/…`, `search/src/main/resources/opensearch/items-index.json`; Test `ItemIndexIT.java`, `ItemChangeReaderTest.java`.

**Produces:**

```java
sealed interface ItemChange { record Upsert(ItemDocument document, long version) …; record Delete(UUID id) … }
interface ItemIndex {
    void apply(String index, List<ItemChange> changes);              // bulk, внешняя версия; конфликт версии — не ошибка
    SearchResult search(SearchQuery query);                          // всегда через псевдоним "items"
    String checksum();                                               // тот же формат, что CardStore.checksum()
}
```

- Топик `catalog.public.item`: `cleanup.policy=compact`, ключ — id, значение — JSON без схемы (SMT `ExtractNewRecordState`, удаление → tombstone), `decimal.handling.mode=string`, `column.include.list` перечисляет столбцы явно.
- `GET /api/search?q=&category=&limit=` → `{total, facets: {WEAPONS: n, …}, items: [{id, name, category, score}]}`; `GET /api/search/checksum`; `X-Store-Time-Us`, как в каталоге.
- OpenSearch: `action.auto_create_index=false`, heap 768m.

- [ ] Step 1: ИТ: `newerVersionWins`, `olderVersionIsIgnored`, `sameEventTwiceChangesNothing`, `tombstoneDeletes`; `ItemChangeReaderTest` на записанных сообщениях Debezium (вставка, изменение, tombstone, неизвестное поле).
- [ ] Step 2: прогон — Expected: FAIL. Step 3: реализовать `search`, Compose, коннектор; MongoDB поднимается как replica set из одного узла через healthcheck.
- [ ] Step 4: `scripts/e2e.sh` — Expected: `E2E OK`; внутри: изделие из каталога находится поиском ≤ 10 с, изменение цены увеличивает версию в индексе, удаление убирает, обе контрольные суммы равны, корзина отвечает, режим `mongo` отвечает на те же запросы каталога.
- [ ] Step 5: `docker stats` в конце e2e в `target/`; сумма лимитов — в learning-notes. Commit + impact.

### Task 5: Перестройка индекса и учения P1–P4

**Files:** Create `search/src/main/java/**/application/IndexGenerations.java`, `scripts/drills.sh`; Test `IndexGenerationsIT.java`.

**Consumes:** `ItemIndex`, скрипты задачи 4. **Produces:** `POST /api/search/rebuild` → 202, `GET /api/search/rebuild` → `{generation, state: BUILDING|LIVE, lag}`.

- Поколение — индекс `items-<yyyyMMddHHmmss>` и своя группа Kafka с тем же именем. Новое читает топик с начала; когда догнало конец, псевдоним `items` переключается одной операцией, старое останавливается и удаляется. Потребитель нового поколения продолжает работать, поэтому записи между «догнало» и «переключено» не теряются. При старте без псевдонима поколение строится само.

- [ ] Step 1: ИТ: `rebuildKeepsWritesMadeMeanwhile` (запись в топик во время перестройки → есть после переключения), `searchAnswersFromTheOldIndexMeanwhile`, `deletedIndexIsNotCreatedSilently` (удалить индекс, прислать событие → ошибка и повтор, индекса с угаданной схемой нет), `startWithoutAliasBuildsAGeneration`.
- [ ] Step 2: прогон — Expected: FAIL. Step 3: реализовать `IndexGenerations`.
- [ ] Step 4: `drills.sh [1|2|3|4|all]`, строка `row N <scenario> <catalog-checksum> <index-checksum> <measure> ok|FAIL`: 1 — OpenSearch остановлен, 200 изменений в каталоге, все 2xx, после старта время до равенства сумм; 2 — индекс удалён (поиск отвечает ошибкой, а не пустым успехом) → rebuild → суммы равны; 3 — группа сброшена на начало → суммы равны, версии не уменьшились; 4 — Valkey `kill -9` без AOF (корзины пропали) и с `appendfsync everysec` (корзины старше 2 с на месте).
- [ ] Step 5: `drills.sh all` дважды подряд — Expected: `ok` во всех строках. Commit + impact.

### Task 6: Данные и поединки

**Files:** Create `scripts/generate.py`, `scripts/load.sh`, `scripts/duel.sh`, `scripts/duel_report.py`, `duel/{cards.js,search.js,queries.json}`, `catalog/src/main/resources/db/migration/V3__text_search.sql`; Modify `catalog` (`GET /api/items/search`, тот же ответ, что у `/api/search`), `search/…/items-index.json` (немецкий анализатор, `dictionary_decompounder`). Test: `scripts/test/{generate-fixture.sh,duel-report-fixture.sh}`, `TextSearchIT.java`, `SearchQualityIT.java`.

- [ ] Step 1: `generate-fixture.sh`: одно зерно даёт одинаковый файл дважды; 5 000 изделий, все три категории, составные слова есть. `queries.json`: 18 запросов с ожидаемыми id — точное слово, опечатка, множественное число, составное слово, два слова, фильтр по категории (по 3). Разметка готова **до** настройки обоих поисков и дальше не меняется; правка — только с Ruling.
- [ ] Step 2: `TextSearchIT` / `SearchQualityIT`: доля запросов, где ожидаемое изделие в первых пяти. Порога победы нет, тест печатает таблицу и падает, если точное слово не найдено. Expected сначала: FAIL.
- [ ] Step 3: PostgreSQL: столбец `tsvector` (`german`), GIN, `pg_trgm` для опечаток и частей слова, ранжирование; OpenSearch: анализатор, `fuzziness: AUTO`, фасеты. Обе стороны настраиваются с одинаковым старанием, каждая настройка — строка в learning-notes.
- [ ] Step 4: `duel.sh cards|search [count]`: загрузка, `ANALYZE` / refresh, прогрев, три прогона с чередованием сторон, k6 берёт время из `X-Store-Time-Us`; объёмы — `pg_total_relation_size` / `collStats` / `_stats`. `duel_report.py` печатает таблицу и применяет правило победы; фикстура проверяет случаи «умеет то, чего нет», «в 3 раза быстрее», «в 2,9 раза — PostgreSQL достаточно».
- [ ] Step 5: оба поединка на 100 000 — Expected: таблицы с вердиктом, `duel.sh` завершился с 0 при любом победителе. Commit + impact.

### Task 7: Gherkin и CI

**Files:** Create `e2e/features/{01-cards,02-basket,03-search}.feature`, `28-bdd-e2e/src/main/java/**/steps/domain/ShopSteps.java`, `.github/workflows/30-polyglot-persistence.yml`; Modify `28-bdd-e2e/README.md`, `.github/workflows/{28-bdd-e2e,textbook}.yml`.

- [ ] Step 1: сценарии словами домена: свойства по категориям и отказ на неверное, одновременная правка, корзина со сроком жизни, изделие появляется в поиске, поиск по опечатке. `28-bdd-e2e/scripts/run.sh 30-polyglot-persistence` — Expected сначала: undefined steps.
- [ ] Step 2: `ShopSteps`; техника — готовые `HttpSteps`, `WaitSteps`, `ComposeSteps`. Expected: зелёный прогон на стеке `stack-up.sh`.
- [ ] Step 3: workflow: `verify` → `checks` (права скриптов, ShellCheck, фикстуры) → `e2e` (bash и Gherkin на одном стеке, `drills.sh all` и `duel.sh` на 5 000 только на отсутствие ошибок), `concurrency`, `timeout-minutes`, `docker-hub-mirror`, диагностика при падении. Публикации образов нет.
- [ ] Step 4: `actionlint`-совместимый YAML, commit + impact.

### Task 8: Документы и учебник

**Files:** Create `docs/{start,architecture,learning-notes}.md`, `docs/adr/0042-storage-per-task.md`, `docs/adr/0043-search-as-cdc-projection.md`, `docs/textbook/ru/modules/ROOT/pages/design/storage-choice.adoc`; Modify `README.md` (подпроект и корень), `docs/adr/README.md`, `docs/technology-catalog.md`, `docs/twelve-factor-audit.md`, `docs/domain.md` (корзина), `docs/textbook/{chapters-plan.md,questions.md,antora-playbook.yml}`, `docs/textbook/ru/antora.yml` (`sp-30`, scan), `nav.adoc` (вложена под `design/data.adoc`), `design/data.adoc` (ссылка), `acquire/licenses-sbom.adoc` (MongoDB и SSPL как пример).

- [ ] Step 1: статья 2.6.8 «Какое хранилище выбрать», разделы 2.6.8.1–2.6.8.9 одного уровня: виды хранилищ (определение и пример каждого) → документы: JSONB и MongoDB → ключ-значение: корзина → поиск → поиск как проекция (и почему не сага) → таблицы против outbox → чем платят за каждое новое хранилище → таблица выбора (включая графы, колоночные, временные ряды одной строкой) → вопросы. Сначала определения и примеры, потом подводные камни.
- [ ] Step 2: learning-notes: таблицы поединков с объёмом, числом прогонов и железом; учения P1–P4; настройки обеих сторон.
- [ ] Step 3: поиск по всей книге того, что подпроект сдвинул: числа подпроектов и ADR, пометки «нет», листинги `lines=` из изменённых в ветке файлов (сравнить показанный фрагмент до и после), главы, которым нужна ссылка на 2.6.8.
- [ ] Step 4: `docs/textbook/scripts/build.sh --all` — Expected: `ok    site in …`, без предупреждений о ссылках и нумерации. `22-quality-gates/scripts/test/twelve-factor-check.sh` — Expected: OK.
- [ ] Step 5: commit + impact; финальное ревью ветки, PR.
