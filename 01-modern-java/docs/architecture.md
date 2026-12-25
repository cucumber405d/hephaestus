# Архитектура — 01-modern-java

Каталог примеров, а не сервис: слоёв нет, ArchUnit не применяется.

## Модули `features` и `next`

Пакет может использовать типы
из пакетов **более ранних** версий, но не более поздних.

| Версия | Пакет | Классы | JEP / API |
|---|---|---|---|
| 9 | `java09` | `Material`, `MaterialCatalog`, `PriceFormatter`, `SupplierClient` | JEP 269 (collection factories), JEP 213 (private interface methods), `CompletableFuture.copy/completeOnTimeout`, `Stream.takeWhile/dropWhile/iterate`, `Optional.or` |
| 10 | `java10` | `OrderSnapshot` | JEP 286 (`var`), `List.copyOf` |
| 11 | `java11` | `PriceListParser`, `SupplierHttpGateway` | JEP 321 (`HttpClient`), JEP 323 (`var` в лямбдах), `String.lines/strip/isBlank/repeat`, `Files.readString/writeString`, `Predicate.not` |
| 12 | `java12` | `OrderStatistics` | `Collectors.teeing`, `String.transform/indent` |
| 14 | `java14` | `OrderStatus`, `OrderWorkflow` | JEP 361 (switch expressions), JEP 358 (helpful NPE) |
| 15 | `java15` | `OrderTemplates` | JEP 378 (text blocks) |
| 16 | `java16` | `Money`, `OrderLine` | JEP 395 (records), JEP 394 (`instanceof` patterns), `Stream.toList/mapMulti` |
| 17 | `java17` | `PaymentResult` | JEP 409 (sealed), JEP 356 (`RandomGenerator`), `HexFormat` |
| 18 | `java18` | — (learning test) | JEP 400 (UTF-8 by default), JEP 413 (`@snippet`, см. `Money`) |
| 21 | `java21` | `SupplierFanOut`, `PaymentHandler`, `ForgeQueue`, `WorkItem` | JEP 444 (virtual threads), JEP 440 (record patterns), JEP 441 (switch patterns), JEP 431 (sequenced collections), `Math.clamp`, `StringBuilder.repeat` |
| 22 | `java22` | `NativeStrings`, `NativeSort`, `OffHeapBuffer`, `UnnamedExamples` | JEP 454 (FFM API), JEP 456 (unnamed variables & patterns) |
| 23 | `java23` | `MaterialGrade` | JEP 467 (Markdown doc comments) |
| 24 | `java24` | `PriceGatherers`, `ClassInspector`; тест `PinningTest` | JEP 485 (Stream Gatherers), JEP 484 (Class-File API), JEP 491 (VT без pinning на `synchronized`) |
| 25 | `java25` | `RequestContext`, `WorkOrder`, `SmithOrder`, `ModuleImportExample`; `scripts/Inventory.java` | JEP 506 (scoped values), JEP 513 (flexible constructor bodies), JEP 511 (module imports), JEP 512 (compact source files) |
| 26 | `java26` (`next`) | `Http3Probe` | JEP 517 (HTTP/3 для `HttpClient`) — финальная |
| 27 | `java27` (`next`) | `SupplierAggregator`, `SupplierOffer`, `StatusCodes`, `TariffTable`, `KeyPem` | JEP 533 (structured concurrency, 7-е превью), JEP 532 (primitive patterns, 5-е превью), JEP 531 (lazy constants, 3-е превью), JEP 538 (PEM, 3-е превью) |

## Модуль `patterns`

Java 25, без Spring и новых зависимостей; из `features` берёт `Money` и `Material`. Пакет
`de.ibikus.appa.hephaestus.modernjava.patterns.<паттерн>`, пакеты друг от друга не зависят. Исключение — `ai.*`: они
знают интерфейс `ai.Model`, а в тестах за ним стоит `ScriptedModel` с написанными заранее ответами. Такие тесты доказывают
ход управления, а не качество ответов. Тест доказывает свойство,
ради которого паттерн существует. Почему отдельный модуль — [ADR-0044](../../docs/adr/0044-classic-patterns-in-01.md),
описание паттернов — глава 2.8 учебника.

| Пакет | Классы | Что доказывает тест |
|---|---|---|
| `prototype` | `BladeSpec` | копия отличается одной частью, образец не меняется, остальные части общие |
| `bridge` | `Notice` (`OrderReady`, `PaymentReminder`), `Channel` (`EmailChannel`, `SmsChannel`) | любое уведомление идёт через любой канал; новый канал не меняет уведомлений |
| `composite` | `OrderPosition`: `Piece`, `Kit` | вложенный комплект отвечает как изделие; вложить комплект в себя нельзя |
| `decorator` | `PriceList`, `Discounted`, `WithShipping` | порядок обёрток меняет цену |
| `facade` | `OrderDesk`; внутри пакета `Stock`, `Cashier`, `CourierBook` | один вызов, отмена резерва при отказе оплаты; снаружи виден только фасад |
| `flyweight` | `Billet`, `MaterialShelf` | один объект на материал, в том числе при одновременных запросах |
| `interpreter` | `Item`, `Rule`, `RuleParser` | приоритет `and` и `or`, скобки; текст → дерево → текст |
| `iterator` | `OrderArchive`, `Page` | страница загружается, только когда нужна |
| `mediator` | `Foreman`, `Smith` | наковальня переходит следующему, кузнецы не знают друг о друге |
| `memento` | `BladeDesign` | возврат к снимку; снимок не показывает содержимого |
| `visitor` | `WorkStep`, `MinutesVisitor`, `WorkPlan` | посетитель и `switch` дают одно и то же; новый подтип ломает компиляцию обоих (тест запускает `javac`) |
| `workerthread` | `ForgeCrew` | полная очередь отказывает; закрытие доделывает принятое; ошибка не стоит потока |
| `proactor` | `EchoServer`, `Connection` | один поток обслуживает 20 открытых соединений |
| `contentrouter` | `ContentRouter`, `OrderMessage`; в тестах — `OrderMessageBuilder` (строитель тестовых данных) | сообщение попадает ровно в один канал, неизвестное не теряется |
| `splitter` | `OrderSplitter`, `AnswerAggregator`; `StockRequest`, `StockAnswer`, `OrderAnswer` | ответы в любом порядке; повтор не заменяет недостающий; по сроку — неполный результат |
| `resequencer` | `Resequencer` | порядок восстановлен; за разрывом хранится только окно |
| `claimcheck` | `DrawingStore`, `Claim`, `OrderMessage` | сообщение мало при любом чертеже; подмена и пропажа замечены |
| `wiretap` | `WireTap` | упавший или зависший слушатель не задерживает канал |
| `pipesfilters` | `Pipeline`, `Pipe`, `Filter`; `PriceLines`, `Offer` | первый результат — до конца ввода; медленный конец притормаживает начало |
| `blackboard` | `PlanningRoom`, `Board`, `Fact`, `Expert`, `Experts` | ответ не зависит от порядка экспертов |
| `reactor` | `Reactor`, `Handler`, `EchoHandler` | один поток на 20 соединений; ждущий обработчик останавливает всех |
| `halfsync` | `FurnaceWatch`, `Receiver`, `Reading` | приём идёт, пока рабочие стоят; лишнее отброшено и посчитано |
| `actor` | `Actor`, `StockKeeper` | 1000 одновременных запросов, отдано ровно 100; сообщения по одному |
| `presentation` | `OrderForm`, `OrderPresenter` (MVP), `OrderScreen` (модель представления), `OrderViewModel` (MVVM), `Property` (связывание данных) | кто обновляет представление: презентер, само представление, привязка |
| `servicelocator` | `Services`, `LocatingOrderDesk`, `InjectedOrderDesk`, `Stock`, `Courier` | забытая зависимость: при создании или посреди заказа |
| `leaderelection` | `Candidate`, `Lease`, `LeaseStore`, `InMemoryLeaseStore`, `SupplierOrders` | из двадцати одновременно выбран один; проснувшемуся бывшему главному отказано по номеру |
| `audittrail` | `AuditTrail` | правка, пропажа и перестановка заметны; отрезанный конец и пересчитанная цепочка — только по хешу, хранимому отдельно |
| `ai.thoughttree` | `ThoughtTree` | вторая ветвь находит то, что жадный поиск пропускает; отсечённая не стоит вызовов |
| `ai.agentloop` | `FurnaceAgent`, `Goal`, `Furnace` | шаг исходит из нового измерения; цель засчитывает термометр, а не модель; предел печи и число шагов держит код |
| `ai.planner` | `PlanningAgent` | негодный план отвергнут до первого шага; после сбоя новый план знает сделанное |
| `ai.supervisor` | `Supervisor` | без ясного согласия текст не одобрен; число кругов ограничено |
| `ai.crew` | `Crew` | специалисты работают одновременно и видят только свою часть; недостающие названы |
| `ai.agentmemory` | `LongTermMemory`, `RememberingAgent` | новый сеанс помнит старый; чужих фактов не видно; забыть можно всё |
| `ai.feedback` | `PromptChooser` | лучший вариант берут всё чаще, остальные не забыты |
| `ai.graph` | `Graph` | переход по состоянию, цикл с пределом, продолжение с отметки без нового вызова модели |
| `ai.answercache` | `AnswerCache` | другой артикул — другой вопрос, хотя векторы равны; новая версия справочника обесценивает ответы |
| `pages` | `PageServer`, `PageController`, `OrderListPage`, `OrderPage`, `Template`, `Html`, `Order` | контроллер на страницу; данные не становятся разметкой |
