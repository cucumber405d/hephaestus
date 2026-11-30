package de.ibikus.appa.hephaestus.wf.ordering;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

/** A real Temporal server (the CLI's dev server, in-memory) for tests that must see the real protocol. */
@TestConfiguration(proxyBeanMethods = false)
public class TemporalContainers {

    /** The image of the Temporal CLI; the same tag as in compose.yaml. */
    public static final String IMAGE = "temporalio/temporal:1.10.1";

    @Bean
    GenericContainer<?> temporal() {
        return new GenericContainer<>(DockerImageName.parse(IMAGE))
                .withCommand("server", "start-dev", "--ip", "0.0.0.0")
                .withExposedPorts(7233)
                .waitingFor(Wait.forListeningPort());
    }

    @Bean
    DynamicPropertyRegistrar temporalTarget(GenericContainer<?> temporal) {
        return registry -> registry.add(
                "spring.temporal.connection.target", () -> temporal.getHost() + ":" + temporal.getMappedPort(7233));
    }
}
