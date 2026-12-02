package de.ibikus.appa.hephaestus.mesh.ordering.adapter.out.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.mesh.ordering.adapter.out.inventory.InventoryResilienceProperties.Resilience;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.web.client.RestClient;

/** The timeouts that make the comparison with the mesh fair. */
class InventoryClientPropertiesTest {

    /** The mesh route gives a reservation 3 s in total; without Resilience4j we must wait longer than that. */
    private static final Duration MESH_REQUEST_TIMEOUT = Duration.ofSeconds(3);

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(InventoryClientConfiguration.class)
            .withBean(RestClient.Builder.class, RestClient::builder)
            .withBean(InventoryHttpAdapter.class)
            .withPropertyValues("inventory.url=http://inventory");

    @Test
    void noneModeReadTimeoutIsAboveMeshTimeout() {
        context.run(it -> {
            assertThat(it.getBean(InventoryResilienceProperties.class).resilience())
                    .isEqualTo(Resilience.NONE);
            assertThat(InventoryClientConfiguration.readTimeout(
                            it.getBean(InventoryClientProperties.class),
                            it.getBean(InventoryResilienceProperties.class)))
                    .isGreaterThan(MESH_REQUEST_TIMEOUT);
        });
    }

    @Test
    void r4jModeUsesTheOneSecondAttemptTimeout() {
        context.withPropertyValues("ordering.inventory.resilience=r4j").run(it -> {
            assertThat(it.getBean(de.ibikus.appa.hephaestus.mesh.ordering.application.port.out.InventoryPort.class))
                    .isInstanceOf(ResilientInventoryClient.class);
            assertThat(it.getBean(InventoryResilienceProperties.class).resilience())
                    .isEqualTo(Resilience.R4J);
            assertThat(InventoryClientConfiguration.readTimeout(
                            it.getBean(InventoryClientProperties.class),
                            it.getBean(InventoryResilienceProperties.class)))
                    .isEqualTo(Duration.ofSeconds(1));
        });
    }
}
