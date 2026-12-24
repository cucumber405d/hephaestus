// One model of the whole workshop (Structurizr DSL): the views at the bottom are cut from it, the textbook (chapter 2.1)
// renders two of them through Kroki. Decision: docs/adr/0045-architecture-model-and-arc42.md.
//
// How a slice is marked: the numbers in square brackets at the end of a description name the subprojects whose code
// or manifests show the element or the relationship. scripts/check.sh looks up every topic, path and gRPC service
// named in a relationship in those subprojects, and the "code" property of every container.
//
// Arrows follow the data: a consumer polls Kafka, but the arrow goes from Kafka to the consumer.
// Without a view key Kroki draws the first view. The textbook relies on it: asciidoctor-kroki 0.18.1 loses the option
// view-key when it sends a long text by POST. So "context" is first, and "containers" is first once it is left out.
// Kroki reads this file without the file system around it: no !include, !docs or !adrs here.
workspace "Hephaestus" "Мастерская Гефеста: общая модель учебных подпроектов" {

    configuration {
        scope softwaresystem
    }

    model {
        customer = person "Покупатель" "Ищет изделия, заказывает, следит за заказом. Роль Keycloak customer в 07"
        smith = person "Кузнец" "Берёт наряды и завершает их. Роль smith есть в Keycloak 07, но наряды её не проверяют"
        admin = person "Администратор" "Видит все заказы в 07, переключает и перестраивает, смотрит Grafana"

        supplier = softwareSystem "Поставщик материалов" "Нестабильный внешний API. В репозитории его играет заглушка [08, 13, 14, 15, 16, 24]" "External"
        github = softwareSystem "GitHub" "Репозиторий с манифестами и реестр образов GHCR [05]" "External"
        languageModel = softwareSystem "Языковая модель" "Ollama с открытой моделью рядом со стендом. В CI её играет заглушка [31]" "External"
        backupStorage = softwareSystem "S3-хранилище бэкапов" "SeaweedFS в контейнере вне кластера [29]" "External"

        // tag::workshop[]
        workshop = softwareSystem "Мастерская Гефеста" "Не одна развёрнутая система: каждый подпроект показывает свой срез. Номера в скобках - подпроекты, где элемент есть в коде" {

            group "Ordering" {
                ordering = container "Ordering" "Заказы, сага, котировки [06, 07, 09, 10, 11, 12, 14, 15, 16, 17, 19, 23]" "Spring Boot 4, Java 25" {
                    properties {
                        "code" "ordering"
                    }
                }
                orderingDb = container "БД Ordering" "Заказы; где есть события - сага и outbox [06, 07, 09, 10, 11, 12, 14, 15, 16, 17, 19, 23]" "PostgreSQL" "Database" {
                    properties {
                        "code" "jdbc:postgresql"
                    }
                }
            }
            // end::workshop[]

            group "Catalog" {
                catalog = container "Catalog" "Изделия и цены [02, 03, 18, 30]" "Spring Boot 4, Java 25" {
                    properties {
                        "code" "catalog"
                    }
                }
                catalogDb = container "БД Catalog" "Изделия, история цен [02, 03, 18, 29, 30]" "PostgreSQL" "Database" {
                    properties {
                        "code" "postgres"
                    }
                }
                catalogMongo = container "Catalog на MongoDB" "Второе хранилище того же порта, только для сравнения [30]" "MongoDB" "Database" {
                    properties {
                        "code" "mongo"
                    }
                }
                search = container "Search" "Проекция каталога для поиска [30]" "Spring Boot 4, Java 25" {
                    properties {
                        "code" "search"
                    }
                }
                searchIndex = container "Поисковый индекс" "Поколения индекса за псевдонимом items [30]" "OpenSearch" "Database" {
                    properties {
                        "code" "opensearch"
                    }
                }
            }

            group "Basket" {
                basket = container "Basket" "Корзина до заказа [30]" "Spring Boot 4, Java 25" {
                    properties {
                        "code" "basket"
                    }
                }
                basketStore = container "Хранилище корзин" "Срок жизни 30 минут [30]" "Valkey" "Database" {
                    properties {
                        "code" "valkey"
                    }
                }
            }

            group "Advisor" {
                advisor = container "Advisor" "Помощник: отвечает по справочнику, предлагает изделие, проверяет ответ модели [31]" "Spring Boot 4, Spring AI, Java 25" {
                    properties {
                        "code" "advisor"
                    }
                }
                advisorDb = container "БД Advisor" "Справочник с векторами, разговоры, предложения [31]" "PostgreSQL, pgvector" "Database" {
                    properties {
                        "code" "pgvector"
                    }
                }
                showcase = container "Workshop" "Изделия, остаток и корзины помощника, инструменты MCP только для чтения [31]" "Spring Boot 4, Java 25" {
                    properties {
                        "code" "workshop"
                    }
                }
                showcaseDb = container "БД Workshop" "Изделия и подтверждённые покупки [31]" "PostgreSQL" "Database" {
                    properties {
                        "code" "postgres"
                    }
                }
            }

            group "Inventory" {
                inventory = container "Inventory" "Остатки и резервы, предложения поставщика [06, 07, 08, 10, 11, 12, 17, 19, 23, 24]" "Spring Boot 4, Java 25" {
                    properties {
                        "code" "inventory"
                    }
                }
                inventoryDb = container "БД Inventory" "Остатки и резервы [06, 07, 08, 10, 11, 12, 17, 19, 23, 24]" "PostgreSQL" "Database" {
                    properties {
                        "code" "jdbc:postgresql"
                    }
                }
                offerCache = container "Кэш предложений" "Последний живой ответ поставщика [08, 24]" "Redis" "Database" {
                    properties {
                        "code" "redis"
                    }
                }
            }

            group "Payment" {
                payment = container "Payment" "Лимиты и резерв денег. Провайдер оплаты - часть самого сервиса, внешнего вызова нет [10, 11, 12, 17]" "Spring Boot 4, Java 25" {
                    properties {
                        "code" "payment"
                    }
                }
                paymentDb = container "БД Payment" "Лимиты и резервы [10, 11, 12, 17]" "PostgreSQL" "Database" {
                    properties {
                        "code" "jdbc:postgresql"
                    }
                }
            }

            group "Delivery" {
                delivery = container "Delivery" "Отправка заказа [10, 11, 12, 17]" "Spring Boot 4, Java 25" {
                    properties {
                        "code" "delivery"
                    }
                }
                deliveryDb = container "БД Delivery" "Доставки [10, 11, 12, 17]" "PostgreSQL" "Database" {
                    properties {
                        "code" "jdbc:postgresql"
                    }
                }
            }

            group "Notification" {
                notification = container "Notification" "Уведомления о заказах [09]" "Spring Boot 4, Java 25" {
                    properties {
                        "code" "notification"
                    }
                }
                notificationDb = container "БД Notification" "Обработанные события, уведомления [09]" "PostgreSQL" "Database" {
                    properties {
                        "code" "notification-db"
                    }
                }
            }

            group "Forge" {
                forge = container "forge-service" "Наряды, материалы, котировки; в 16 - журнал событий [13, 14, 15, 16]" "Spring Boot 4, Java 25" {
                    properties {
                        "code" "forge-service"
                    }
                }
                forgeDb = container "БД Forge" "Наряды и склад материалов; в 16 - журнал и проекции [13, 14, 15, 16]" "PostgreSQL" "Database" {
                    properties {
                        "code" "forge"
                    }
                }
            }

            group "Монолит до выноса Forge" {
                monolith = container "Модульный монолит" "Модули Ordering, Inventory, Forge, Supplier в одном процессе [13]" "Spring Boot 4, Spring Modulith" {
                    properties {
                        "code" "modular"
                    }
                }
                monolithDb = container "БД workshop" "Своя схема у каждого модуля [13]" "PostgreSQL" "Database" {
                    properties {
                        "code" "workshop"
                    }
                }
            }

            group "Платформа и общие сервисы" {
                edge = container "Envoy Gateway" "Вход в кластер, маршруты *.localtest.me [05, 06, 07, 12, 13, 15, 16, 17, 19, 23]" "Gateway API" "Platform" {
                    properties {
                        "code" "HTTPRoute"
                    }
                }
                shopGateway = container "Шлюз магазина" "Публичные пути; в 07 - вход пользователя и сессия (BFF) [06, 07, 19, 23]" "Spring Cloud Gateway MVC" {
                    properties {
                        "code" "gateway"
                    }
                }
                sessions = container "Сессии шлюза" "Spring Session [07]" "Redis" "Database" {
                    properties {
                        "code" "redis"
                    }
                }
                kafka = container "Kafka" "События, команды, изменения таблиц. В кластере - Strimzi [05, 09, 10, 11, 12, 13, 14, 15, 16, 30]" "Apache Kafka" "Platform,Queue" {
                    properties {
                        "code" "kafka"
                    }
                }
                connect = container "Kafka Connect" "Читает журнал PostgreSQL [15, 30]" "Debezium" "Platform" {
                    properties {
                        "code" "io.debezium.connector.postgresql.PostgresConnector"
                    }
                }
                registry = container "Реестр схем" "Схемы Avro [14, 15, 16]" "Apicurio" "Platform" {
                    properties {
                        "code" "apicurio"
                    }
                }
                temporal = container "Temporal" "История саги, таймеры, очереди задач [17]" "Temporal" "Platform" {
                    properties {
                        "code" "temporal"
                    }
                }
                flags = container "flagd" "Флаги функций [23]" "OpenFeature" "Platform" {
                    properties {
                        "code" "flagd"
                    }
                }
                keycloak = container "Keycloak" "Пользователи, роли, токены: контекст Customer [05, 07]" "OpenID Connect" "Platform" {
                    properties {
                        "code" "keycloak"
                    }
                }
                lgtm = container "LGTM" "Метрики, трейсы, логи, Grafana [05, 11, 12]" "OpenTelemetry, Grafana" "Platform" {
                    properties {
                        "code" "lgtm"
                    }
                }
                argocd = container "Argo CD" "Приводит кластер к состоянию из Git [05]" "Argo CD" "Platform" {
                    properties {
                        "code" "argocd"
                    }
                }
            }
        }

        // The summary for the context view; without it Structurizr would lift the first container relationship
        customer -> workshop "Ищет изделия, собирает корзину, заказывает" "HTTP"
        smith -> workshop "Берёт и завершает наряды" "HTTP"
        admin -> workshop "Смотрит заказы и дашборды, переключает и перестраивает" "HTTP"
        workshop -> supplier "Спрашивает предложения, заказывает материал" "HTTP"
        workshop -> github "Argo CD читает манифесты" "HTTPS"
        workshop -> backupStorage "Архивирует журнал и копии базы" "S3"

        // Tags of relationships (Sync, Saga, Orders, Forge, Cdc) name the flow: the views below select by them.
        // People. Edge and shop gateway are optional: in Compose a service is called directly
        customer -> edge "shop.localtest.me [06]; secure-shop.localtest.me [07]; orders.localtest.me [12]; workshop.localtest.me [13]; cdc.localtest.me [15]; es.localtest.me [16]; wf.localtest.me [17]; mesh.localtest.me [19]; flags.localtest.me [23]" "HTTP"
        customer -> shopGateway "Заказывает и смотрит остатки: /api/orders, /api/stock [06, 07, 19, 23]" "HTTP"
        customer -> ordering "Заказывает: /api/orders [09, 10, 11, 14, 15, 16, 17]" "HTTP"
        customer -> monolith "Заказывает: /api/orders [13]" "HTTP"
        customer -> catalog "Смотрит изделия: /api/items [02, 03, 18, 30]" "HTTP"
        customer -> basket "Собирает корзину: /api/baskets [30]" "HTTP"
        customer -> advisor "Спрашивает и подтверждает покупку: /api/chat, /api/proposals [31]" "HTTP"
        customer -> search "Ищет: /api/search [30]" "HTTP"
        smith -> forge "Берёт и завершает наряды: /api/work-orders [13, 14, 15, 16]" "HTTP"
        smith -> monolith "Доделывает старые наряды: /api/work-orders [13]" "HTTP"
        admin -> shopGateway "Смотрит любой заказ: /api/orders [07]" "HTTP"
        admin -> monolith "Переключает Forge: /admin/forge/cutover [13]" "HTTP"
        admin -> search "Перестраивает индекс: /api/search/rebuild [30]" "HTTP"
        admin -> lgtm "Смотрит дашборды: grafana.localtest.me [05]" "HTTP"

        // Synchronous calls
        edge -> shopGateway "shop.localtest.me [06]; secure-shop.localtest.me [07]; mesh.localtest.me [19]; flags.localtest.me [23]" "HTTP"
        edge -> ordering "orders.localtest.me [12]" "HTTP" "Saga"
        edge -> ordering "cdc.localtest.me [15]; es.localtest.me [16]" "HTTP" "Forge"
        edge -> ordering "wf.localtest.me [17]" "HTTP" "Temporal"
        edge -> monolith "workshop.localtest.me [13]" "HTTP"
        edge -> forge "Наряды: /api/work-orders [13, 15, 16]" "HTTP"
        shopGateway -> ordering "/api/orders [06, 07, 19, 23]" "HTTP"
        shopGateway -> inventory "/api/stock [06, 07, 19, 23]" "HTTP"
        shopGateway -> sessions "Хранит сессии [07]" "Redis"
        shopGateway -> keycloak "Вход: code + PKCE [07]" "OpenID Connect"
        ordering -> inventory "Резервирует товар: /api/reservations, /api/stock [06, 07, 19, 23]" "HTTP" "Sync"
        ordering -> forge "Котировка: QuoteService [14, 15, 16]" "gRPC" "Sync"
        ordering -> keycloak "Токен сервиса: client credentials; ключи JWKS [07]" "OAuth 2.0"
        inventory -> keycloak "Ключи JWKS [07]" "HTTP"
        ordering -> flags "Получает флаги [23]" "gRPC"
        inventory -> supplier "Предложение: /api/offers [08, 24]" "HTTP, JSON"
        forge -> supplier "Заказ материала: /lieferant/bestellung [13, 14, 15, 16]" "HTTP, XML"
        monolith -> supplier "Заказ материала: /lieferant/bestellung [13]" "HTTP, XML"
        forge -> monolith "Читает старые наряды: /internal/work-orders [13]" "HTTP"

        // Kafka: who publishes what, who gets what
        // tag::saga[]
        ordering -> kafka "ordering.events, payment.commands, inventory.commands, delivery.commands [10, 11, 12]" "Kafka" "Saga"
        kafka -> payment "ordering.events, inventory.events, delivery.events, payment.commands [10, 11, 12]" "Kafka" "Saga"
        payment -> kafka "payment.events, ordering.replies [10, 11, 12]" "Kafka" "Saga"
        kafka -> inventory "payment.events, delivery.events, inventory.commands [10, 11, 12]" "Kafka" "Saga"
        inventory -> kafka "inventory.events, ordering.replies [10, 11, 12]" "Kafka" "Saga"
        kafka -> delivery "inventory.events, delivery.commands [10, 11, 12]" "Kafka" "Saga"
        delivery -> kafka "delivery.events, ordering.replies [10, 11, 12]" "Kafka" "Saga"
        kafka -> ordering "ordering.replies, payment.events, inventory.events, delivery.events [10, 11, 12]" "Kafka" "Saga"
        // end::saga[]
        ordering -> kafka "orders.events [09]" "Kafka" "Orders"
        kafka -> notification "orders.events [09]" "Kafka" "Orders"
        ordering -> kafka "forge.requests [14]; es.forge.requests [16]" "Kafka" "Forge"
        kafka -> forge "forge.requests [13, 14]; cdc.forge.requests [15]; es.forge.requests [16]" "Kafka" "Forge"
        forge -> kafka "forge.events [13, 14]; cdc.forge.events [15]; es.forge.events [16]" "Kafka" "Forge"
        kafka -> ordering "forge.events [14]; cdc.forge.events [15]; es.forge.events [16]" "Kafka" "Forge"
        monolith -> kafka "forge.requests [13]" "Kafka" "Forge"
        kafka -> monolith "forge.events [13]" "Kafka" "Forge"
        ordering -> registry "Схемы Avro [14, 15, 16]" "HTTP"
        forge -> registry "Схемы Avro [14, 15, 16]" "HTTP"

        // Change data capture
        catalogDb -> connect "Журнал: публикация cdc_items [30]" "pgoutput"
        connect -> kafka "catalog.public.item [30]" "Kafka" "Cdc"
        kafka -> search "catalog.public.item [30]" "Kafka" "Cdc"
        orderingDb -> connect "Журнал: публикация cdc_outbox [15]" "pgoutput"
        connect -> kafka "cdc.forge.requests [15]" "Kafka" "Forge"

        // Temporal: the services poll their task queues, they never call each other
        ordering -> temporal "Запускает сагу, опрашивает свою очередь [17]" "gRPC"
        payment -> temporal "Опрашивает свою очередь [17]" "gRPC"
        inventory -> temporal "Опрашивает свою очередь [17]" "gRPC"
        delivery -> temporal "Опрашивает свою очередь [17]" "gRPC"

        // Own stores
        ordering -> orderingDb "Читает и пишет заказы [06, 07, 09, 10, 11, 12, 14, 15, 16, 17, 19, 23]" "JDBC"
        catalog -> catalogDb "Читает и пишет [02, 03, 18, 30]" "JDBC"
        catalog -> catalogMongo "Читает и пишет при CATALOG_STORE=mongo [30]" "MongoDB"
        search -> searchIndex "Пишет пачками, ищет [30]" "HTTP"
        basket -> basketStore "Скрипты Lua [30]" "RESP"
        advisor -> languageModel "Маршрут, вызов инструментов, ответ, эмбеддинги [31]" "HTTP"
        advisor -> showcase "Инструменты findItems и stockOf; корзина после подтверждения: /api/baskets [31]" "MCP, HTTP"
        advisor -> advisorDb "Поиск по векторам и словам [31]" "JDBC"
        showcase -> showcaseDb "Изделия и корзины [31]" "JDBC"
        inventory -> inventoryDb "Читает и пишет [06, 07, 08, 10, 11, 12, 17, 19, 23, 24]" "JDBC"
        inventory -> offerCache "Последний живой ответ [08, 24]" "Redis"
        payment -> paymentDb "Читает и пишет [10, 11, 12, 17]" "JDBC"
        delivery -> deliveryDb "Читает и пишет [10, 11, 12, 17]" "JDBC"
        notification -> notificationDb "Читает и пишет [09]" "JDBC"
        forge -> forgeDb "Читает и пишет [13, 14, 15, 16]" "JDBC"
        monolith -> monolithDb "Читает и пишет [13]" "JDBC"

        // Operations
        ordering -> lgtm "Телеметрия [11, 12]" "OTLP" "Telemetry"
        payment -> lgtm "Телеметрия [11, 12]" "OTLP" "Telemetry"
        inventory -> lgtm "Телеметрия [11, 12]" "OTLP" "Telemetry"
        delivery -> lgtm "Телеметрия [11, 12]" "OTLP" "Telemetry"
        argocd -> github "Читает манифесты [05]" "HTTPS"
        catalogDb -> backupStorage "Журнал и базовые копии: hephaestus-backups [29]" "S3"

        // The saga under load (12) on the shared kind cluster: platform/kind/cluster.yaml, 12-scaling-operations/k8s
        kind = deploymentEnvironment "kind" {
            deploymentNode "Ноутбук" "Docker Desktop" "Docker" {
                deploymentNode "Кластер hephaestus" "Один control plane, два worker" "kind" {
                    hostPort = infrastructureNode "Порт 80 хоста" "127.0.0.1:80 на NodePort 30080" "kind extraPortMappings"
                    deploymentNode "envoy-gateway-system" "Вход" "Namespace" {
                        edgeOnKind = containerInstance edge
                    }
                    deploymentNode "hephaestus-12" "Сервисы саги и их базы" "Namespace" {
                        deploymentNode "ordering" "KEDA: CPU и лаг Kafka" "Deployment" "" "2..6" {
                            containerInstance ordering
                        }
                        deploymentNode "payment" "KEDA: лаг Kafka" "Deployment" "" "1..6" {
                            containerInstance payment
                        }
                        deploymentNode "inventory" "KEDA: лаг Kafka" "Deployment" "" "1..6" {
                            containerInstance inventory
                        }
                        deploymentNode "delivery" "KEDA: лаг Kafka" "Deployment" "" "1..3" {
                            containerInstance delivery
                        }
                        deploymentNode "CloudNativePG" "Один экземпляр на базу" "Cluster" {
                            containerInstance orderingDb
                            containerInstance paymentDb
                            containerInstance inventoryDb
                            containerInstance deliveryDb
                        }
                    }
                    deploymentNode "kafka" "Брокер платформы" "Namespace" {
                        deploymentNode "platform" "Один брокер, Strimzi" "Kafka" {
                            containerInstance kafka
                        }
                    }
                    deploymentNode "observability" "Телеметрия" "Namespace" {
                        containerInstance lgtm
                    }
                    hostPort -> edgeOnKind "Передаёт запросы" "HTTP"
                }
            }
        }
    }

    // tag::views[]
    views {
        // tag::context[]
        systemContext workshop "context" "Контекст: люди и внешние системы" {
            include *
            autoLayout lr
        }
        // end::context[]

        container workshop "containers" "Сервисы и синхронные вызовы" {
            include customer smith admin supplier
            include shopGateway ordering inventory forge catalog search basket advisor showcase languageModel
            autoLayout lr
        }
        // end::views[]

        container workshop "saga" "Топики саги: 10, 11, 12" {
            include ordering payment inventory delivery kafka
            exclude "relationship.tag==Sync"
            exclude "relationship.tag==Orders"
            exclude "relationship.tag==Forge"
            autoLayout lr
        }

        container workshop "events" "Остальные топики: уведомления, наряды, каталог" {
            include ordering orderingDb notification forge catalogDb connect kafka search
            exclude "relationship.tag==Sync"
            exclude "relationship.tag==Saga"
            autoLayout lr
        }

        container workshop "monolith" "Срез подпроекта 13: Forge вынесен из монолита" {
            include customer smith admin supplier edge monolith monolithDb kafka forge forgeDb
            autoLayout lr
        }

        container workshop "stores" "Хранилища каждого сервиса" {
            include catalog catalogDb catalogMongo search searchIndex basket basketStore
            include advisor advisorDb showcase showcaseDb
            include ordering orderingDb inventory inventoryDb offerCache payment paymentDb delivery deliveryDb
            include notification notificationDb forge forgeDb shopGateway sessions backupStorage
            exclude "relationship.tag==Sync"
            exclude "shopGateway -> ordering"
            exclude "shopGateway -> inventory"
            autoLayout lr
        }

        container workshop "platform" "Платформа и сервисы, которые ею пользуются" {
            include edge keycloak registry temporal flags lgtm argocd github
            include shopGateway ordering inventory payment delivery forge
            exclude "relationship.tag==Sync"
            exclude "shopGateway -> ordering"
            exclude "shopGateway -> inventory"
            autoLayout lr
        }

        dynamic workshop "order-saga" "Подпроект 10, оркестрация: заказ, который удался" {
            customer -> ordering "POST /api/orders"
            ordering -> orderingDb "Заказ, сага и ReservePayment в outbox - одна транзакция"
            ordering -> kafka "ReservePayment в payment.commands"
            kafka -> payment "ReservePayment"
            payment -> kafka "PaymentReserved в ordering.replies"
            kafka -> ordering "PaymentReserved"
            ordering -> kafka "ReserveStock в inventory.commands"
            kafka -> inventory "ReserveStock"
            inventory -> kafka "StockReserved в ordering.replies"
            kafka -> ordering "StockReserved"
            ordering -> kafka "ScheduleDelivery в delivery.commands"
            kafka -> delivery "ScheduleDelivery"
            delivery -> kafka "DeliveryScheduled в ordering.replies"
            kafka -> ordering "DeliveryScheduled: заказ CONFIRMED"
            autoLayout lr
        }

        dynamic workshop "catalog-to-search" "Подпроект 30: изменение изделия доходит до поиска" {
            catalog -> catalogDb "Новая цена и строка истории - одна транзакция"
            catalogDb -> connect "Строка таблицы item из журнала"
            connect -> kafka "Запись в catalog.public.item, ключ - id изделия"
            kafka -> search "Пачка записей"
            search -> searchIndex "Документ с версией изделия: старая версия отклоняется"
            customer -> search "GET /api/search"
            search -> searchIndex "Запрос через псевдоним items"
            autoLayout lr
        }

        deployment workshop kind "kind" "Подпроект 12 на общем кластере kind" {
            include *
            exclude "relationship.tag==Sync"
            exclude "relationship.tag==Orders"
            exclude "relationship.tag==Forge"
            exclude "relationship.tag==Temporal"
            autoLayout lr
        }

        styles {
            element "Element" {
                color "#ffffff"
                background "#1168bd"
            }
            element "Person" {
                shape Person
                background "#08427b"
            }
            element "External" {
                background "#6b6b6b"
            }
            element "Platform" {
                background "#4a6d7c"
            }
            element "Database" {
                shape Cylinder
            }
            element "Queue" {
                shape Pipe
            }
            element "Infrastructure Node" {
                background "#ffffff"
                color "#000000"
            }
            element "Deployment Node" {
                background "#ffffff"
                color "#000000"
            }
        }
    }
}
