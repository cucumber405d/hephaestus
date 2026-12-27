# OWASP ASVS 5.0.0, уровень 1: каталог (02) и шлюз (07)

Проверено по коду 2026-12-25. Источник номеров — [OWASP Application Security Verification Standard
5.0.0](https://github.com/OWASP/ASVS/tree/v5.0.0), © The OWASP Foundation, лицензия
[CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). Требования пересказаны коротко своими словами:
точный текст — только в стандарте.

**Область:** `02` — каталог, `07` — шлюз вместе с realm Keycloak, которому он поручает вход. У Ordering и Inventory
взято только то, без чего шлюз не проверить: роли и владение. Угрозы тех же сервисов — в
[threat-model.md](threat-model.md).

**Правило:** требование выполнено, когда есть и защита, и тест в репозитории. Нет теста — «не выполнено», даже если
защита работает; в замечании тогда стоит «нет теста». Требование для двух сервисов выполнено, только если выполнено в
обоих.

**Итог:** в уровне 70 требований. К этим сервисам относятся 52: выполнено 21, не выполнено 31; у 14 из этих 31 причина
— «нет теста», у остальных не хватает самой защиты или описания. Ещё 18 не относятся. До уровня 1 ни каталог, ни шлюз
не дотягивают, и это честный ответ для учебного стенда на HTTP.

## Требования

| Номер | О чём | Где | Статус | Код | Тест | Замечание |
|---|---|---|---|---|---|---|
| V1.2.2 | Чужие данные в собранных адресах закодированы | 07 | не выполнено | [application.yaml](../../07-security/gateway/src/main/resources/application.yaml) | — | адрес возврата строится из заголовка `Host`; чужой адрес отсекает только список в Keycloak |
| V1.2.3 | JSON собирается без возможности вставить своё | 02 | не выполнено | [ItemsController.java](../../02-rest-service/catalog/src/main/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/in/web/ItemsController.java) | — | нет теста; JSON пишет Jackson, а не склейка строк |
| V1.2.4 | Запросы к базе защищены от инъекций | 02 | выполнено | [ItemSpecifications.java](../../02-rest-service/catalog/src/main/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/out/persistence/ItemSpecifications.java), [JdbcIdempotencyStore.java](../../02-rest-service/catalog/src/main/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/out/persistence/JdbcIdempotencyStore.java) | [ItemSearchIT.wildcardCharactersMatchLiterally](../../02-rest-service/catalog/src/test/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/out/persistence/ItemSearchIT.java), [ItemSearchControllerTest.unknownSortFieldIsABadRequest](../../02-rest-service/catalog/src/test/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/in/web/ItemSearchControllerTest.java) | тесты берут `%`, `_` и чужое поле сортировки; случая с кавычкой нет |
| V2.1.1 | Правила проверки входных данных описаны | 02 | выполнено | [catalog-api.yaml](../../02-rest-service/catalog/src/main/resources/static/catalog-api.yaml) | [GeneratedApiTest.contractParsesWithoutMessages](../../02-rest-service/catalog/src/test/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/in/web/GeneratedApiTest.java) | правила — в контракте OpenAPI |
| V2.2.1 | Входные данные сверяются с ожидаемым видом и пределами | 02 | выполнено | [NewItem.java](../../02-rest-service/catalog/src/main/java/de/ibikus/appa/hephaestus/restservice/catalog/domain/NewItem.java), [Money.java](../../02-rest-service/catalog/src/main/java/de/ibikus/appa/hephaestus/restservice/catalog/domain/Money.java) | [ItemsControllerTest.priceWithThreeFractionDigitsIsRejected](../../02-rest-service/catalog/src/test/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/in/web/ItemsControllerTest.java), [NewItemTest.ofRejectsMissingRequiredValuesAsInvalid](../../02-rest-service/catalog/src/test/java/de/ibikus/appa/hephaestus/restservice/catalog/domain/NewItemTest.java) | |
| V2.2.2 | Проверка идёт на сервере | 02 | выполнено | [NewItem.java](../../02-rest-service/catalog/src/main/java/de/ibikus/appa/hephaestus/restservice/catalog/domain/NewItem.java), [MergePatchParser.java](../../02-rest-service/catalog/src/main/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/in/web/MergePatchParser.java) | [NewItemTest.descriptionAboveTheLimitIsRejected](../../02-rest-service/catalog/src/test/java/de/ibikus/appa/hephaestus/restservice/catalog/domain/NewItemTest.java), [MergePatchParserTest.wrongTypesAreRejected](../../02-rest-service/catalog/src/test/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/in/web/MergePatchParserTest.java) | |
| V3.2.1 | Браузер не примет ответ API за страницу | 02, 07 | не выполнено | [SecurityConfiguration.java](../../07-security/gateway/src/main/java/de/ibikus/appa/hephaestus/security/gateway/SecurityConfiguration.java) | — | `nosniff` шлют оба (каталог — `OperationsIT.everyAnswerForbidsTypeSniffing`); CSP нет у обоих |
| V3.3.1 | Cookie помечены `Secure` и имеют защитный префикс | 07 | не выполнено | [application.yaml](../../07-security/gateway/src/main/resources/application.yaml) | — | ни у `SESSION`, ни у `XSRF-TOKEN` |
| V3.4.1 | HSTS не меньше года | 02, 07 | не выполнено | [application.yaml](../../07-security/gateway/src/main/resources/application.yaml) | — | сервисы работают по HTTP |
| V3.5.1 | Запросы с чужого сайта отсекаются | 07 | выполнено | [SecurityConfiguration.java](../../07-security/gateway/src/main/java/de/ibikus/appa/hephaestus/security/gateway/SecurityConfiguration.java) | [GatewayBffIT.postWithoutCsrfHeaderIs403AndReachesNoBackend](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/GatewayBffIT.java) | у каталога нет cookie, подделывать нечего |
| V3.5.3 | Изменяют только POST, PUT, PATCH и DELETE | 02, 07 | выполнено | [catalog-api.yaml](../../02-rest-service/catalog/src/main/resources/static/catalog-api.yaml), [SecurityConfiguration.java](../../07-security/gateway/src/main/java/de/ibikus/appa/hephaestus/security/gateway/SecurityConfiguration.java) | [CatalogScenarioIT.clientJourneyFollowsTheContract](../../02-rest-service/catalog/src/test/java/de/ibikus/appa/hephaestus/restservice/catalog/CatalogScenarioIT.java), [GatewayBffIT.logoutEndsTheSession](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/GatewayBffIT.java) | |
| V4.1.1 | `Content-Type` верен и называет кодировку | 02, 07 | не выполнено | [catalog-api.yaml](../../02-rest-service/catalog/src/main/resources/static/catalog-api.yaml) | — | каталог отдаёт свой YAML как `application/octet-stream`, а Swagger UI — без кодировки |
| V6.1.1 | Описана защита от подбора паролей | 07 | выполнено | [hephaestus-realm.json](../../07-security/keycloak/hephaestus-realm.json), [learning-notes.md](../../07-security/docs/learning-notes.md) | [KeycloakRealmIT.guessingLocksTheUser](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/KeycloakRealmIT.java) | описано там же, вместе с защитой от блокировки назло |
| V6.2.1 | Пароль не короче 8 знаков | 07 | выполнено | [hephaestus-realm.json](../../07-security/keycloak/hephaestus-realm.json) | [KeycloakRealmIT.aShortPasswordIsRefused](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/KeycloakRealmIT.java) | не короче 15 |
| V6.2.2 | Пользователь может сменить пароль | 07 | не выполнено | [hephaestus-realm.json](../../07-security/keycloak/hephaestus-realm.json) | — | нет теста; смена — забота Keycloak |
| V6.2.3 | Для смены нужен текущий пароль | 07 | не выполнено | [hephaestus-realm.json](../../07-security/keycloak/hephaestus-realm.json) | — | нет теста; поведение Keycloak не проверялось |
| V6.2.4 | Пароль сверяется со списком самых частых | 07 | не выполнено | [hephaestus-realm.json](../../07-security/keycloak/hephaestus-realm.json) | — | списка нет: Keycloak берёт его из файла, который надо положить в образ; длина от 15 знаков такую проверку не заменяет |
| V6.2.5 | Нет требований к составу пароля | 07 | выполнено | [hephaestus-realm.json](../../07-security/keycloak/hephaestus-realm.json) | [KeycloakRealmIT.aShortPasswordIsRefused](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/KeycloakRealmIT.java) | пароль из одних строчных букв принят |
| V6.2.6 | Поле пароля скрывает ввод | 07 | не выполнено | [hephaestus-realm.json](../../07-security/keycloak/hephaestus-realm.json) | — | нет теста; форма Keycloak |
| V6.2.7 | Вставка и менеджеры паролей разрешены | 07 | не выполнено | [hephaestus-realm.json](../../07-security/keycloak/hephaestus-realm.json) | — | нет теста; форма Keycloak |
| V6.2.8 | Пароль сверяется без изменений | 07 | не выполнено | [hephaestus-realm.json](../../07-security/keycloak/hephaestus-realm.json) | — | нет теста; поведение Keycloak |
| V6.3.1 | Подбор паролей сдерживается | 07 | выполнено | [hephaestus-realm.json](../../07-security/keycloak/hephaestus-realm.json) | [KeycloakRealmIT.guessingLocksTheUser](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/KeycloakRealmIT.java) | на настоящем Keycloak |
| V6.3.2 | Нет стандартных учётных записей | 07 | не выполнено | [hephaestus-realm.json](../../07-security/keycloak/hephaestus-realm.json) | — | есть `admin` с паролем из Git — намеренно, для стенда |
| V6.4.2 | Нет подсказок и «секретных вопросов» | 07 | не выполнено | [hephaestus-realm.json](../../07-security/keycloak/hephaestus-realm.json) | — | нет теста; в realm их нет |
| V7.2.1 | Сессию проверяет сервер | 07 | выполнено | [SecurityConfiguration.java](../../07-security/gateway/src/main/java/de/ibikus/appa/hephaestus/security/gateway/SecurityConfiguration.java) | [SharedSessionIT.aSessionStartedOnOneInstanceIsValidOnAnother](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/SharedSessionIT.java), [GatewayBffIT.anonymousApiCallIs401AndReachesNoBackend](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/GatewayBffIT.java) | сессия хранится в Redis |
| V7.2.2 | Токен сессии создаётся при работе, а не задан заранее | 07 | выполнено | [application.yaml](../../07-security/gateway/src/main/resources/application.yaml) | [SharedSessionIT.aSessionStartedOnOneInstanceIsValidOnAnother](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/SharedSessionIT.java) | |
| V7.2.3 | В номере сессии не меньше 128 случайных бит | 07 | выполнено | [SecurityConfiguration.java](../../07-security/gateway/src/main/java/de/ibikus/appa/hephaestus/security/gateway/SecurityConfiguration.java) | [GatewayBffIT.theSessionIdHasAtLeast128RandomBits](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/GatewayBffIT.java) | 256 бит из `SecureRandom` |
| V7.2.4 | При входе номер сессии меняется | 07 | выполнено | [SecurityConfiguration.java](../../07-security/gateway/src/main/java/de/ibikus/appa/hephaestus/security/gateway/SecurityConfiguration.java) | [GatewayBffIT.loginChangesTheSessionId](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/GatewayBffIT.java) | |
| V7.4.1 | После выхода сессией не воспользоваться | 07 | выполнено | [SecurityConfiguration.java](../../07-security/gateway/src/main/java/de/ibikus/appa/hephaestus/security/gateway/SecurityConfiguration.java) | [GatewayBffIT.aCopiedSessionCookieIsWorthlessAfterTheLogout](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/GatewayBffIT.java) | |
| V7.4.2 | Отключение пользователя завершает его сессии | 07 | не выполнено | [SecurityConfiguration.java](../../07-security/gateway/src/main/java/de/ibikus/appa/hephaestus/security/gateway/SecurityConfiguration.java) | — | шлюз об отключении не узнаёт |
| V8.1.1 | Правила доступа описаны | 02, 07 | не выполнено | [SecurityConfiguration.java](../../07-security/ordering/src/main/java/de/ibikus/appa/hephaestus/security/ordering/adapter/in/web/SecurityConfiguration.java) | — | для 07 есть [таблица ролей](../../07-security/docs/start.md), для каталога правил нет |
| V8.2.1 | Функции доступны только тем, кому разрешены | 02, 07 | не выполнено | [SecurityConfiguration.java](../../07-security/ordering/src/main/java/de/ibikus/appa/hephaestus/security/ordering/adapter/in/web/SecurityConfiguration.java) | — | каталог меняет кто угодно; в 07 роли проверяет `OrdersControllerTest.smithMayNotPlaceOrders` |
| V8.2.2 | Чужие данные недоступны по номеру | 07 | выполнено | [Requester.java](../../07-security/ordering/src/main/java/de/ibikus/appa/hephaestus/security/ordering/domain/Requester.java) | [OrdersControllerTest.anotherCustomersOrderIs404](../../07-security/ordering/src/test/java/de/ibikus/appa/hephaestus/security/ordering/adapter/in/web/OrdersControllerTest.java) | проверяет Ordering за шлюзом; у каталога данных с владельцем нет |
| V8.3.1 | Права проверяет сервер, а не клиент | 07 | выполнено | [SecurityConfiguration.java](../../07-security/ordering/src/main/java/de/ibikus/appa/hephaestus/security/ordering/adapter/in/web/SecurityConfiguration.java) | [OrdersControllerTest.smithMayNotPlaceOrders](../../07-security/ordering/src/test/java/de/ibikus/appa/hephaestus/security/ordering/adapter/in/web/OrdersControllerTest.java) | |
| V9.1.1 | Подпись токена проверяется до чтения | 07 | выполнено | [SecurityConfiguration.java](../../07-security/gateway/src/main/java/de/ibikus/appa/hephaestus/security/gateway/SecurityConfiguration.java) | [GatewayBffIT.idTokenSignedWithAnotherKeyIsRejected](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/GatewayBffIT.java) | ID-токен в шлюзе |
| V9.1.2 | Алгоритмы подписи — из списка разрешённых | 07 | не выполнено | [SecurityConfiguration.java](../../07-security/gateway/src/main/java/de/ibikus/appa/hephaestus/security/gateway/SecurityConfiguration.java) | — | нет теста; список задаёт Spring Security, а не мы |
| V9.1.3 | Ключи — только из настроенного источника | 07 | не выполнено | [application.yaml](../../07-security/gateway/src/main/resources/application.yaml) | — | нет теста; адрес ключей задан в настройке |
| V9.2.1 | Просроченный токен не принимается | 07 | выполнено | [SecurityConfiguration.java](../../07-security/gateway/src/main/java/de/ibikus/appa/hephaestus/security/gateway/SecurityConfiguration.java) | [GatewayBffIT.expiredIdTokenIsRejected](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/GatewayBffIT.java) | ID-токен в шлюзе |
| V10.4.1 | Адреса возврата — точный список | 07 | не выполнено | [hephaestus-realm.json](../../07-security/keycloak/hephaestus-realm.json) | — | нет теста с чужим адресом; список в realm точный |
| V10.4.2 | Код авторизации действует один раз | 07 | не выполнено | [hephaestus-realm.json](../../07-security/keycloak/hephaestus-realm.json) | — | нет теста; поведение Keycloak |
| V10.4.3 | Код живёт не дольше 10 минут | 07 | не выполнено | [hephaestus-realm.json](../../07-security/keycloak/hephaestus-realm.json) | — | нет теста; срок в realm не задан |
| V10.4.4 | Клиенту разрешены только нужные способы входа | 07 | не выполнено | [hephaestus-realm.json](../../07-security/keycloak/hephaestus-realm.json) | — | `shop-cli` получает токен по паролю, стандарт это запрещает |
| V10.4.5 | Украденный refresh token публичного клиента не использовать повторно | 07 | не выполнено | [hephaestus-realm.json](../../07-security/keycloak/hephaestus-realm.json) | — | `shop-cli` публичный, смена refresh token в realm не включена |
| V11.4.1 | Хеш-функции — только надёжные | 02, 07 | выполнено | [ItemService.java](../../02-rest-service/catalog/src/main/java/de/ibikus/appa/hephaestus/restservice/catalog/application/service/ItemService.java), [SecurityConfiguration.java](../../07-security/gateway/src/main/java/de/ibikus/appa/hephaestus/security/gateway/SecurityConfiguration.java) | [ItemServiceTest.sameKeyWithDifferentDataIsAConflict](../../02-rest-service/catalog/src/test/java/de/ibikus/appa/hephaestus/restservice/catalog/application/service/ItemServiceTest.java), [GatewayBffIT.loginIsAuthorizationCodeWithPkceS256](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/GatewayBffIT.java) | SHA-256; MD5 в Ordering — угроза T6, вне этой области |
| V12.1.1 | Только TLS 1.2 и 1.3 | 02, 07 | не выполнено | [gateway.yaml](../../07-security/k8s/gateway.yaml) | — | TLS нет |
| V12.2.1 | Снаружи только HTTPS | 02, 07 | не выполнено | [gateway.yaml](../../07-security/k8s/gateway.yaml) | — | вход по HTTP; HTTPS показан в 21 |
| V12.2.2 | Сертификат от публичного центра | 02, 07 | не выполнено | [gateway.yaml](../../07-security/k8s/gateway.yaml) | — | сертификата нет; в 21 — собственный центр |
| V13.4.1 | `.git` не попадает в поставку | 02, 07 | не выполнено | [ItemsController.java](../../02-rest-service/catalog/src/main/java/de/ibikus/appa/hephaestus/restservice/catalog/adapter/in/web/ItemsController.java) | — | нет теста; каталог на `/.git/config` ответил 404 |
| V14.2.1 | В адресах нет секретов и токенов | 02, 07 | выполнено | [SecurityConfiguration.java](../../07-security/gateway/src/main/java/de/ibikus/appa/hephaestus/security/gateway/SecurityConfiguration.java), [application.yaml](../../07-security/gateway/src/main/resources/application.yaml) | [GatewayBffIT.ordersGoToOrderingWithTheUsersTokenAndWithoutCookies](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/GatewayBffIT.java), [GatewayBffIT.loginIsAuthorizationCodeWithPkceS256](../../07-security/gateway/src/test/java/de/ibikus/appa/hephaestus/security/gateway/GatewayBffIT.java) | токен — в заголовке, секрет клиента — тоже; каталог секретов не принимает |
| V15.1.1 | Описаны сроки устранения уязвимостей в библиотеках | 02, 07 | не выполнено | [renovate.json](../../renovate.json) | — | обновления приходят раз в неделю, но сроков никто не записал |
| V15.2.1 | Библиотеки укладываются в эти сроки | 02, 07 | не выполнено | [renovate.json](../../renovate.json) | — | без сроков проверять нечего |
| V15.3.1 | Ответ содержит только нужные поля | 02, 07 | не выполнено | [catalog-api.yaml](../../02-rest-service/catalog/src/main/resources/static/catalog-api.yaml), [MeController.java](../../07-security/gateway/src/main/java/de/ibikus/appa/hephaestus/security/gateway/MeController.java) | — | нет теста, что лишних полей нет; оба отдают отдельные DTO |

## Не относится

- V1.2.1, V1.3.1, V3.2.2, V14.3.1 — своих страниц у сервисов нет: ни вывода HTML, ни редактора, ни данных в хранилище браузера.
- V1.2.5, V1.3.2 — сервисы не запускают команд ОС и не выполняют введённые выражения.
- V1.5.1 — XML не принимается: каталог отвечает на него 415.
- V2.3.1 — нет деловых процессов из нескольких шагов.
- V3.4.2, V3.5.2 — CORS не включён: ответа для чужого сайта нет, и защита от подделки запросов на CORS не опирается.
- V4.4.1 — WebSocket не используется.
- V5.2.1, V5.2.2, V5.3.1, V5.3.2 — файлы не загружаются и не создаются по запросу.
- V6.4.1 — система не выдаёт начальных паролей и кодов активации.
- V11.3.1, V11.3.2 — сервисы сами ничего не шифруют.

## Что изменилось после первой проверки

Первая проверка 2026-12-25 насчитала 12 выполненных требований. Четыре защиты работали, но без теста: V7.2.4, V7.4.1,
V9.1.1, V9.2.1. Тесты написаны и доказаны поломкой: без защиты каждый из них падает. Пяти требованиям не хватало самой
защиты, описания или проверки, и они появились: V6.1.1, V6.2.1, V6.2.5, V6.3.1 в realm и V7.2.3 в шлюзе.

## Что изменило бы картину

1. **Список частых паролей** для Keycloak — файл в образе или в томе (V6.2.4).
2. **HTTPS.** Закрывает V3.3.1, V3.4.1, V12.1.1 и V12.2.1; как это делается, показано в 21.
3. **Вход в каталог.** V8.1.1 и V8.2.1 без него не выполнить.
