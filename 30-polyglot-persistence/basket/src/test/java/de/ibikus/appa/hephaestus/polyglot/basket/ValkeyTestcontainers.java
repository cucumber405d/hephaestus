package de.ibikus.appa.hephaestus.polyglot.basket;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;

/** A real Valkey 9. Spring Boot knows no Valkey container, but the name "redis" tells it how to connect. */
@TestConfiguration(proxyBeanMethods = false)
public class ValkeyTestcontainers {

    @Bean
    @ServiceConnection(name = "redis")
    GenericContainer<?> valkeyContainer() {
        return new GenericContainer<>("valkey/valkey:9.2.2").withExposedPorts(6379);
    }
}
