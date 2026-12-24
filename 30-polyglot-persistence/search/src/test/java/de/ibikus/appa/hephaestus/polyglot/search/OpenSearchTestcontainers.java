package de.ibikus.appa.hephaestus.polyglot.search;

import java.time.Duration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

/** A real OpenSearch 3 on one node, without TLS and users, and without creating indexes nobody asked for. */
@TestConfiguration(proxyBeanMethods = false)
public class OpenSearchTestcontainers {

    @Bean
    GenericContainer<?> openSearchContainer() {
        return new GenericContainer<>("opensearchproject/opensearch:3.10.1")
                .withEnv("discovery.type", "single-node")
                .withEnv("DISABLE_SECURITY_PLUGIN", "true")
                .withEnv("DISABLE_INSTALL_DEMO_CONFIG", "true")
                .withEnv("action.auto_create_index", "false")
                .withEnv("OPENSEARCH_JAVA_OPTS", "-Xms512m -Xmx512m")
                .withExposedPorts(9200)
                .waitingFor(Wait.forHttp("/_cluster/health?wait_for_status=yellow")
                        .forPort(9200)
                        .withStartupTimeout(Duration.ofMinutes(3)));
    }

    @Bean
    DynamicPropertyRegistrar openSearchUrl(GenericContainer<?> openSearchContainer) {
        return registry -> registry.add(
                "search.opensearch-url",
                () -> "http://" + openSearchContainer.getHost() + ":" + openSearchContainer.getMappedPort(9200));
    }
}
