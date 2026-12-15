package de.ibikus.appa.hephaestus.knative.inspector;

import static org.assertj.core.api.Assertions.assertThat;

import io.cloudevents.CloudEvent;
import io.cloudevents.core.builder.CloudEventBuilder;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class InspectorTest {

    private final Inspector inspector = new Inspector();

    @Test
    void inspectionIs202() {
        Inspector.Result result = inspector.handle(event(Inspector.INSPECTION));
        assertThat(result.status()).isEqualTo(202);
        assertThat(result.message()).contains("id=e-1").contains("type=" + Inspector.INSPECTION);
    }

    @Test
    void maintenanceIs202() {
        assertThat(inspector.handle(event(Inspector.MAINTENANCE)).status()).isEqualTo(202);
    }

    @Test
    void pingSourceEventIsAnInspection() {
        Inspector.Result result = inspector.handle(event(Inspector.PING));
        assertThat(result.status()).isEqualTo(202);
        assertThat(result.message()).contains("type=" + Inspector.PING);
    }

    @Test
    void unknownTypeIs400() {
        Inspector.Result result = inspector.handle(event("de.ibikus.hephaestus.forge.unknown"));
        assertThat(result.status()).isEqualTo(400);
        assertThat(result.message()).contains("unknown type");
    }

    private static CloudEvent event(String type) {
        return CloudEventBuilder.v1()
                .withId("e-1")
                .withSource(URI.create("/hephaestus/forge"))
                .withType(type)
                .withData("text/plain", "furnace-1".getBytes(StandardCharsets.UTF_8))
                .build();
    }
}
