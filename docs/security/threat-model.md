# Модель угроз: каталог (02) и магазин (07)

Проверено по коду 2026-12-25. Документ отвечает на четыре вопроса: что мы строим, что может пойти не так, что мы с этим
делаем и чем это доказано. Требования OWASP к тем же сервисам — в [asvs-l1.md](asvs-l1.md).

**Область:** каталог [02-rest-service](../../02-rest-service/README.md); шлюз, Ordering, Inventory и realm Keycloak из
[07-security](../../07-security/README.md). Это два отдельных среза: в 07 каталога нет, и вместе они не
разворачиваются. На диаграмме они рядом, потому что модель у них общая. Вне области — сама платформа (Argo CD,
операторы), CI и остальные подпроекты.

**Что защищаем:** заказы покупателей и право их видеть; токены в сессиях; остатки на складе; данные каталога; доступность.

## Потоки данных и границы доверия

Пунктирная рамка — граница доверия. Подписи `S1`, `D2` и другие на потоках — номера угроз из таблицы ниже.

```mermaid
flowchart LR
    buyer([Браузер покупателя])
    client([Клиент каталога])

    subgraph public["Граница 1: вход из внешней сети"]
        gw["Шлюз-BFF (07)"]
        kc["Keycloak: realm hephaestus"]
        catalog["Каталог (02)"]
    end

    subgraph internal["Граница 2: только из кластера"]
        ord["Ordering (07)"]
        inv["Inventory (07)"]
    end

    subgraph stores["Граница 3: хранилища"]
        redis[("Redis: сессии и токены")]
        orddb[("PostgreSQL: заказы")]
        invdb[("PostgreSQL: склад")]
        catdb[("PostgreSQL: каталог")]
    end

    buyer -->|"cookie сессии, CSRF-токен (S4, S6, D2, D3)"| gw
    buyer -->|"имя и пароль (S5, D6)"| kc
    client -->|"JSON без входа (T1, T3, D4, E4)"| catalog
    gw -->|"код + PKCE → токены (S1, S2)"| kc
    gw -->|"сессия (I5)"| redis
    gw -->|"токен покупателя (S3, I1)"| ord
    gw -->|"токен покупателя (E2)"| inv
    ord -->|"токен сервиса (S3)"| inv
    ord -->|"client credentials"| kc
    ord --> orddb
    inv --> invdb
    catalog --> catdb

    style public stroke-dasharray:6 4,fill:none
    style internal stroke-dasharray:6 4,fill:none
    style stores stroke-dasharray:6 4,fill:none
```

- **Граница 1.** Сюда приходит кто угодно. Шлюз и Keycloak требуют вход, каталог — нет.
- **Граница 2.** Снаружи сервисы не видны: шлюз ведёт только на `/api/orders` и `/api/stock`. Сервисы всё равно
  проверяют токен сами и не верят, что запрос пришёл от шлюза.
- **Граница 3.** К базам и Redis должны обращаться только их владельцы; в кластере это записано в NetworkPolicy.

## Угрозы

Буква в номере — категория STRIDE: **S** — подмена, **T** — искажение, **R** — отказ от действия, **I** — раскрытие,
**D** — отказ в обслуживании, **E** — повышение привилегий.

Статус: **закрыта** — есть защита и тест, который её доказывает; **принята** — риск понятен, причина названа;
**открыта** — защиты нет или она не доказана.

| № | Угроза | Где | Защита | Код | Тест | Статус |
|---|---|---|---|---|---|---|
| S1 | Перехваченный код авторизации обменивают на токены | браузер → шлюз → Keycloak | PKCE S256, `state`, `nonce`, секрет клиента | [SecurityConfiguration.java](../../07-security/gateway/src/main/java/de/ibikus/appa/hephaestus/security/gateway/SecurityConfiguration.java) | [GatewayBffIT.loginIsAuthorizationCodeWithPkceS256](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/GatewayBffIT.java) | закрыта |
| S2 | ID token выпустил чужой сервер | шлюз | сверка `iss` с настроенным издателем | [SecurityConfiguration.java](../../07-security/gateway/src/main/java/de/ibikus/appa/hephaestus/security/gateway/SecurityConfiguration.java) | [GatewayBffIT.idTokenFromAnotherIssuerIsRejected](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/GatewayBffIT.java) | закрыта |
| S3 | Запрос в сервис мимо шлюза: без токена или с токеном для другого сервиса | Ordering, Inventory | каждый сервис проверяет токен и его `aud` | [application.yaml](../../07-security/ordering/src/main/resources/application.yaml), [SecurityConfiguration.java](../../07-security/ordering/src/main/java/de/ibikus/appa/hephaestus/security/ordering/adapter/in/web/SecurityConfiguration.java) | [StockControllerTest.stockWithoutTokenIs401](../../07-security/inventory/src/test/java/de/ibikus/appa/hephaestus/security/inventory/adapter/in/web/StockControllerTest.java), [04-services-directly.feature](../../07-security/e2e/features/04-services-directly.feature) | закрыта |
| S4 | Чужой сайт отправляет POST от имени вошедшего покупателя (CSRF) | браузер → шлюз | токен в заголовке `X-XSRF-TOKEN`, `SameSite=Lax` | [SecurityConfiguration.java](../../07-security/gateway/src/main/java/de/ibikus/appa/hephaestus/security/gateway/SecurityConfiguration.java) | [GatewayBffIT.postWithoutCsrfHeaderIs403AndReachesNoBackend](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/GatewayBffIT.java) | закрыта |
| S5 | Подбор пароля | Keycloak | после пяти неверных паролей вход закрыт на минуту, дальше дольше, до 15 минут; пароль не короче 15 знаков | [hephaestus-realm.json](../../07-security/keycloak/hephaestus-realm.json), [keycloak-realm.yaml](../../07-security/k8s/keycloak-realm.yaml) | [KeycloakRealmIT.guessingLocksTheUser](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/KeycloakRealmIT.java), [KeycloakRealmIT.aShortPasswordIsRefused](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/KeycloakRealmIT.java) | закрыта |
| S6 | Cookie сессии читают в открытой сети | браузер → шлюз | `HttpOnly`, но без `Secure`; 07 работает по HTTP | [application.yaml](../../07-security/gateway/src/main/resources/application.yaml) | — | открыта: HTTPS есть только в 21, а там рядом остаётся вход по HTTP |
| S7 | Злоумышленник подсовывает жертве свой номер сессии до входа | шлюз | Spring Security меняет номер при входе | [SecurityConfiguration.java](../../07-security/gateway/src/main/java/de/ibikus/appa/hephaestus/security/gateway/SecurityConfiguration.java) | [GatewayBffIT.loginChangesTheSessionId](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/GatewayBffIT.java) | закрыта |
| S8 | Вход с учебными паролями (они записаны в Git) или через клиента `shop-cli` с выдачей токена по паролю | Keycloak | нет | [hephaestus-realm.json](../../07-security/keycloak/hephaestus-realm.json) | — | принята: одноразовые значения учебного стенда, об этом сказано в [start.md](../../07-security/docs/start.md); на настоящем стенде их быть не должно |
| T1 | SQL в параметрах поиска | каталог → PostgreSQL | Criteria API, параметры JDBC, список полей сортировки | [ItemSpecifications.java](../../02-rest-service/catalog/src/main/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/out/persistence/ItemSpecifications.java), [JdbcIdempotencyStore.java](../../02-rest-service/catalog/src/main/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/out/persistence/JdbcIdempotencyStore.java) | [ItemSearchIT.wildcardCharactersMatchLiterally](../../02-rest-service/catalog/src/test/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/out/persistence/ItemSearchIT.java), [ItemSearchControllerTest.unknownSortFieldIsABadRequest](../../02-rest-service/catalog/src/test/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/in/web/ItemSearchControllerTest.java) | закрыта |
| T2 | Устаревшее изменение затирает чужое | каталог | `If-Match` и версия строки | [ItemsController.java](../../02-rest-service/catalog/src/main/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/in/web/ItemsController.java) | [ConcurrentUpdateIT.concurrentPutsWithTheSameVersionLetExactlyOneWin](../../02-rest-service/catalog/src/test/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/in/web/ConcurrentUpdateIT.java) | закрыта |
| T3 | PATCH меняет поля, которых клиенту трогать нельзя | каталог | список разрешённых полей | [MergePatchParser.java](../../02-rest-service/catalog/src/main/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/in/web/MergePatchParser.java) | [MergePatchParserTest.readOnlyAndUnknownKeysAreRejected](../../02-rest-service/catalog/src/test/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/in/web/MergePatchParserTest.java) | закрыта |
| T4 | Два заказа одновременно забирают последний товар | Inventory | строки склада блокируются до конца транзакции | [ReservationService.java](../../07-security/inventory/src/main/java/de/ibikus/appa/hephaestus/security/inventory/application/service/ReservationService.java) | [ReservationConcurrencyIT.twoOrdersForTheLastUnitsOnlyOneWins](../../07-security/inventory/src/test/java/de/ibikus/appa/hephaestus/security/inventory/adapter/out/persistence/ReservationConcurrencyIT.java) | закрыта |
| T5 | Повтор запроса создаёт второй заказ | Ordering | `Idempotency-Key` | [OrderService.java](../../07-security/ordering/src/main/java/de/ibikus/appa/hephaestus/security/ordering/application/service/OrderService.java) | [OrderingIT.aRepeatWithAnIdempotencyKeyIsStoredOnce](../../07-security/ordering/src/test/java/de/ibikus/appa/hephaestus/security/ordering/OrderingIT.java) | закрыта |
| T6 | Подобрать `Idempotency-Key`, который даст номер чужого заказа: номер считается через MD5 (`nameUUIDFromBytes`) | Ordering | в хеш входит `sub` покупателя с длиной; найденный по повтору заказ отдаётся только владельцу | [OrderService.java](../../07-security/ordering/src/main/java/de/ibikus/appa/hephaestus/security/ordering/application/service/OrderService.java) | [OrderServiceTest.aRepeatNeverReturnsTheOrderOfAnotherCustomer](../../07-security/ordering/src/test/java/de/ibikus/appa/hephaestus/security/ordering/application/service/OrderServiceTest.java), [OrderServiceTest.aConcurrentRepeatNeverReturnsTheOrderOfAnotherCustomer](../../07-security/ordering/src/test/java/de/ibikus/appa/hephaestus/security/ordering/application/service/OrderServiceTest.java) | закрыта |
| T7 | Запросы между сервисами читают или меняют внутри кластера | шлюз → сервисы → базы | нет: внутри 07 обычный HTTP | [application.yaml](../../07-security/ordering/src/main/resources/application.yaml) | — | принята: взаимный TLS показан в [19-service-mesh](../../19-service-mesh/README.md) |
| T8 | Под тем же тегом в реестре лежит другой образ | реестр → кластер | нет: образы указаны тегом, а не digest | [kustomization.yaml](../../07-security/k8s/kustomization.yaml) | — | принята: подпись, digest и допуск показаны на этих же сервисах в [21-supply-chain-secrets](../../21-supply-chain-secrets/README.md) |
| R1 | «Я этого не заказывал»; администратор читал чужой заказ и отрицает это | Ordering | журнал аудита: запись в одной транзакции с заказом, изменить и удалить её не даёт триггер | [V2__audit.sql](../../07-security/ordering/src/main/resources/db/migration/V2__audit.sql), [JpaOrderRepository.java](../../07-security/ordering/src/main/java/de/ibikus/appa/hephaestus/security/ordering/adapter/out/persistence/JpaOrderRepository.java) | [OrderingIT.placingAnOrderLeavesOneAuditEntry](../../07-security/ordering/src/test/java/de/ibikus/appa/hephaestus/security/ordering/OrderingIT.java), [OrderingIT.theAuditTrailCannotBeRewritten](../../07-security/ordering/src/test/java/de/ibikus/appa/hephaestus/security/ordering/OrderingIT.java) | закрыта |
| R2 | «Я этого не удалял» | каталог | нет: автора изменения назвать нельзя, входа в 02 нет | [ItemsController.java](../../02-rest-service/catalog/src/main/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/in/web/ItemsController.java) | — | принята: причина та же, что у E4 |
| I1 | Покупатель открывает чужой заказ по номеру | Ordering | проверка владельца; ответ 404, как на несуществующий | [Requester.java](../../07-security/ordering/src/main/java/de/ibikus/appa/hephaestus/security/ordering/domain/Requester.java), [OrderService.java](../../07-security/ordering/src/main/java/de/ibikus/appa/hephaestus/security/ordering/application/service/OrderService.java) | [OrdersControllerTest.anotherCustomersOrderIs404](../../07-security/ordering/src/test/java/de/ibikus/appa/hephaestus/security/ordering/adapter/in/web/OrdersControllerTest.java), [OrderServiceTest.foreignOrderLooksExactlyLikeAMissingOne](../../07-security/ordering/src/test/java/de/ibikus/appa/hephaestus/security/ordering/application/service/OrderServiceTest.java) | закрыта |
| I2 | Текст исключения уходит клиенту | каталог | общий ответ, подробности только в логе | [ProblemDetailsAdvice.java](../../02-rest-service/catalog/src/main/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/in/web/ProblemDetailsAdvice.java) | [ProblemDetailsAdviceTest.unexpectedExceptionIsAnInternalErrorWithoutDetails](../../02-rest-service/catalog/src/test/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/in/web/ProblemDetailsAdviceTest.java) | закрыта |
| I3 | Скрипт на странице крадёт токены | браузер, шлюз | токены только в сессии на сервере, cookie `HttpOnly` | [SecurityConfiguration.java](../../07-security/gateway/src/main/java/de/ibikus/appa/hephaestus/security/gateway/SecurityConfiguration.java), [application.yaml](../../07-security/gateway/src/main/resources/application.yaml) | [GatewayBffIT.meShowsTheUserAndHandsOutTheCsrfCookie](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/GatewayBffIT.java), [GatewayBffIT.ordersGoToOrderingWithTheUsersTokenAndWithoutCookies](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/GatewayBffIT.java) | закрыта |
| I4 | Секреты клиентов читают в Git | манифесты 07 | нет | [oauth2-secrets.yaml](../../07-security/k8s/oauth2-secrets.yaml) | — | принята: учебные значения; хранение в OpenBao показано в [21-supply-chain-secrets](../../21-supply-chain-secrets/README.md) |
| I5 | Другой pod читает сессии и токены из Redis | Redis | пароль и NetworkPolicy; TLS нет (см. T7) | [redis.yaml](../../07-security/k8s/redis.yaml), [network-policies.yaml](../../07-security/k8s/network-policies.yaml) | [SessionStoreIT.redisAnswersOnlyWithThePassword](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/SessionStoreIT.java) | закрыта |
| D1 | Зависший сервис или Keycloak держит запросы шлюза | шлюз | таймауты соединения и чтения | [application.yaml](../../07-security/gateway/src/main/resources/application.yaml), [KeycloakHttp.java](../../07-security/gateway/src/main/java/de/ibikus/appa/hephaestus/security/gateway/KeycloakHttp.java) | [GatewayBffIT.aHangingBackendIsCutOffByTheReadTimeout](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/GatewayBffIT.java), [GatewayBffIT.aHangingTokenEndpointEndsTheLoginQuickly](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/GatewayBffIT.java) | закрыта |
| D2 | Один вошедший пользователь шлёт сколько угодно запросов | шлюз | не больше 300 запросов к API в минуту, счётчик в Redis общий для всех реплик; дальше 429 и `Retry-After` | [RateLimitFilter.java](../../07-security/gateway/src/main/java/de/ibikus/appa/hephaestus/security/gateway/RateLimitFilter.java) | [RateLimitIT.aUserOverTheLimitGets429AndTheBackendIsLeftAlone](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/RateLimitIT.java) | закрыта |
| D3 | Запросы без входа заполняют Redis | шлюз → Redis | запрос с ответом 401 сессию не создаёт; память Redis ограничена, при нехватке уходит сессия, которой дольше всех не пользовались | [SecurityConfiguration.java](../../07-security/gateway/src/main/java/de/ibikus/appa/hephaestus/security/gateway/SecurityConfiguration.java), [redis.yaml](../../07-security/k8s/redis.yaml) | [GatewayBffIT.anonymousCallsLeaveNoSessionBehind](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/GatewayBffIT.java), [SessionStoreIT.aFloodOfStartedLoginsDoesNotThrowOutAUserAtWork](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/SessionStoreIT.java) | закрыта |
| D4 | Огромное тело запроса | каталог | не больше 64 КиБ, иначе 413; тело без `Content-Length` считается при чтении | [RequestBodyLimitFilter.java](../../02-rest-service/catalog/src/main/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/in/web/RequestBodyLimitFilter.java) | [RequestBodyLimitIT.aBodyThatAnnouncesTooManyBytesIsRefused](../../02-rest-service/catalog/src/test/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/in/web/RequestBodyLimitIT.java), [RequestBodyLimitIT.aChunkedBodyIsRefusedAsSoonAsItIsTooLarge](../../02-rest-service/catalog/src/test/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/in/web/RequestBodyLimitIT.java) | закрыта |
| D5 | Запрос огромной страницы или числа с огромной степенью | каталог | не больше 100 строк, проверка формата до вычислений | [catalog-api.yaml](../../02-rest-service/catalog/src/main/resources/static/catalog-api.yaml), [Money.java](../../02-rest-service/catalog/src/main/java/de/ibikus/appa/hephaestus/restservice/catalog/domain/Money.java) | [ItemSearchControllerTest.pageSizeOutsideBoundsIsABadRequest](../../02-rest-service/catalog/src/test/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/in/web/ItemSearchControllerTest.java), [MoneyTest.hugeExponentIsRejectedQuickly](../../02-rest-service/catalog/src/test/java/de/ibikus/appa/hephaestus/restservice/catalog/domain/MoneyTest.java) | закрыта |
| D6 | Неверными паролями закрывают вход чужому пользователю | Keycloak | блокировка временная, не дольше 15 минут | [hephaestus-realm.json](../../07-security/keycloak/hephaestus-realm.json) | — | принята: это цена защиты от подбора (S5); бессрочной блокировки нет намеренно |
| D7 | Клиент без входа шлёт сколько угодно запросов | каталог | нет | [ItemsController.java](../../02-rest-service/catalog/src/main/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/in/web/ItemsController.java) | — | открыта: пользователя, по которому считать, в 02 нет, а по адресу за общим шлюзом все клиенты — один |
| E1 | Сотрудник без роли `customer` оформляет заказ | Ordering | роль на `POST /api/orders`, остальное запрещено | [SecurityConfiguration.java](../../07-security/ordering/src/main/java/de/ibikus/appa/hephaestus/security/ordering/adapter/in/web/SecurityConfiguration.java) | [OrdersControllerTest.smithMayNotPlaceOrders](../../07-security/ordering/src/test/java/de/ibikus/appa/hephaestus/security/ordering/adapter/in/web/OrdersControllerTest.java), [03-roles-and-ownership.feature](../../07-security/e2e/features/03-roles-and-ownership.feature) | закрыта |
| E2 | Покупатель резервирует товар в обход заказа | шлюз, Inventory | маршрута нет; роль `inventory-reserver` только у сервиса | [SecurityConfiguration.java](../../07-security/inventory/src/main/java/de/ibikus/appa/hephaestus/security/inventory/adapter/in/web/SecurityConfiguration.java), [application.yaml](../../07-security/gateway/src/main/resources/application.yaml) | [GatewayBffIT.internalReservationApiIsNotExposedEvenWhenLoggedIn](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/GatewayBffIT.java), [ReservationsControllerTest.customerTokenCannotReserveDirectly](../../07-security/inventory/src/test/java/de/ibikus/appa/hephaestus/security/inventory/adapter/in/web/ReservationsControllerTest.java) | закрыта |
| E3 | Отключённый в Keycloak пользователь продолжает работать | шлюз | токен доступа живёт пять минут | [hephaestus-realm.json](../../07-security/keycloak/hephaestus-realm.json), [SecurityConfiguration.java](../../07-security/gateway/src/main/java/de/ibikus/appa/hephaestus/security/gateway/SecurityConfiguration.java) | — | открыта: сессия шлюза живёт дальше, `/me` отвечает; выхода по сигналу Keycloak нет |
| E4 | Кто угодно меняет и удаляет товары | каталог | нет: входа в 02 нет совсем | [ItemsController.java](../../02-rest-service/catalog/src/main/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/in/web/ItemsController.java) | — | принята: безопасность — явная «не цель» [спецификации 02](../../02-rest-service/docs/superpowers/specs/2026-11-09-02-rest-service-design.md), её тема — 07; открывать такой каталог в сеть нельзя |
| E5 | Взломанный процесс выходит из контейнера | pod шлюза | не root, корневая ФС только для чтения, capabilities сняты | [gateway.yaml](../../07-security/k8s/gateway.yaml) | — | открыта: настройки есть, но ни теста, ни запрета других настроек в namespace 07 нет |

## Чего модель не говорит

- Что пароль Redis знают только шлюз и сам Redis, видно по манифестам. Что NetworkPolicy не пускает к нему чужой pod,
  на кластере не проверялось.
- Начатый вход по-прежнему создаёт сессию: в ней лежат `state`, `nonce` и ключ PKCE. Наплыв начатых входов вытесняет из
  Redis тех, кто давно ничего не делал: им придётся войти снова. Ограничение частоты (D2) считает только вошедших.
- Настройки Keycloak проверены на настоящем сервере только для входа, блокировки и длины пароля. Остальное его поведение
  не испытывалось.

## Что нашёл проход и что изменилось

Модель написана 2026-12-25 по готовому коду, и часть угроз оказалась открытой. Восемь из них теперь закрыты. Каждое
исправление начиналось с теста, который падал.

| № | Что показала проверка | Что сделано |
|---|---|---|
| D3 | 300 запросов с ответом 401 оставили в Redis 300 сессий по 30 минут | запоминаются только страницы; у Redis есть `maxmemory` и `allkeys-lru` |
| D4 | JSON на 60 МБ с лишним полем принят с ответом 201 | тело не больше 64 КиБ; тот же запрос получает 413 |
| S5 | в realm не было ни защиты от перебора, ни правил для паролей; пароль `bob` проходил | блокировка после пяти попыток, пароль от 15 знаков |
| S7 | защита работала, теста не было | тест; с выключенной защитой он падает |
| I5 | Redis отвечал любому, кто до него дотянулся | пароль из Secret |
| T6 | повтор возвращал найденный заказ, не глядя на владельца | владелец проверяется |
| D2 | один вошедший пользователь мог слать сколько угодно запросов | 300 запросов в минуту на пользователя, счётчик в Redis |
| R1 | о заказе свидетельствовал только сам заказ, его строку можно было изменить | журнал аудита в той же транзакции, изменить его не даёт триггер |

## Как поддерживать

Новый вход, хранилище или внешний сосед — новая стрелка на диаграмме и проход по шести буквам. Статус «закрыта» требует
теста. `docs/security/scripts/check.sh` следит, что ссылки ведут к файлам, а названные тесты существуют; хорош ли тест,
решает человек.
