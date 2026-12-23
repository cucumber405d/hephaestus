package de.ibikus.appa.hephaestus.polyglot.catalog;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.mongodb.MongoDBContainer;
import org.testcontainers.utility.DockerImageName;

/** A real MongoDB 9. One node, but as a replica set: a standalone server has no transactions. */
@TestConfiguration(proxyBeanMethods = false)
public class MongoTestcontainers {

    @Bean
    @ServiceConnection
    MongoDBContainer mongoContainer() {
        return new MongoDBContainer(DockerImageName.parse("mongo:9.0")).withReplicaSet();
    }
}
