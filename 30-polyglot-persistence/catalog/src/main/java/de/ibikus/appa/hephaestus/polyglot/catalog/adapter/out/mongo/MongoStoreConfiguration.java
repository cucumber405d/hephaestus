package de.ibikus.appa.hephaestus.polyglot.catalog.adapter.out.mongo;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoDatabase;
import de.ibikus.appa.hephaestus.polyglot.catalog.application.port.out.CardStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "catalog.store", havingValue = "mongo")
class MongoStoreConfiguration {

    private static final Logger LOG = LoggerFactory.getLogger(MongoStoreConfiguration.class);

    /** Whoever gets the database gets it with its schema: beans are complete before the first request is served. */
    @Bean
    MongoDatabase catalogDatabase(MongoClient client) {
        var database = client.getDatabase("catalog");
        MongoSchemaSetup.apply(database);
        return database;
    }

    @Bean
    CardStore mongoCardStore(MongoClient client, MongoDatabase catalogDatabase) {
        LOG.warn("Cards are kept in MongoDB; Debezium reads only PostgreSQL, so the search index does not follow them");
        return new MongoCardStore(client, catalogDatabase);
    }
}
