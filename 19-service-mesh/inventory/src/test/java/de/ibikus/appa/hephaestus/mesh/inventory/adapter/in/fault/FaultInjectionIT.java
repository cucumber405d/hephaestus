package de.ibikus.appa.hephaestus.mesh.inventory.adapter.in.fault;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.mesh.inventory.PostgresTestcontainers;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

/** Faults on the management port hit the API on the application port, never the actuator. */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"management.server.port=0", "inventory.version=v2"})
@Import(PostgresTestcontainers.class)
class FaultInjectionIT {

    private static final String PROBLEMS = "https://hephaestus.ibikus.de/problems/";

    @Value("${local.server.port}")
    int port;

    @Value("${local.management.port}")
    int managementPort;

    @Autowired
    MeterRegistry meters;

    RestClient api;
    RestClient management;

    @BeforeEach
    void setUp() {
        api = RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .defaultStatusHandler(HttpStatusCode::isError, (request, response) -> {})
                .build();
        management = RestClient.builder()
                .baseUrl("http://localhost:" + managementPort)
                .defaultStatusHandler(HttpStatusCode::isError, (request, response) -> {})
                .build();
    }

    @AfterEach
    void reset() {
        management.delete().uri("/actuator/faults").retrieve().toBodilessEntity();
    }

    @Test
    void errorRateOneTurnsEveryApiCallIntoAnInjected503() {
        setFaults("{\"errorRate\":1.0,\"delayMs\":0}");

        var response = stock();

        assertThat(response.getStatusCode().value()).isEqualTo(503);
        assertThat(response.getBody()).contains(PROBLEMS + "injected-fault");
        assertThat(response.getHeaders().getFirst("X-Inventory-Version")).isEqualTo("v2");
    }

    @Test
    void actuatorIsNeverFaulted() {
        setFaults("{\"errorRate\":1.0,\"delayMs\":0}");

        var health = management.get().uri("/actuator/health").retrieve().toEntity(String.class);

        assertThat(health.getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void currentSettingsAreReadable() {
        setFaults("{\"errorRate\":0.3,\"delayMs\":50}");

        var settings = management.get().uri("/actuator/faults").retrieve().toEntity(String.class);

        assertThat(settings.getBody()).contains("\"errorRate\":0.3").contains("\"delayMs\":50");
    }

    @Test
    void delayHoldsTheResponse() {
        setFaults("{\"errorRate\":0.0,\"delayMs\":200}");

        long start = System.nanoTime();
        var response = stock();
        long millis = (System.nanoTime() - start) / 1_000_000;

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(millis).isGreaterThanOrEqualTo(200);
    }

    @Test
    void invalidSettingsAreABadRequest() {
        var response = management
                .post()
                .uri("/actuator/faults")
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"errorRate\":1.5,\"delayMs\":0}")
                .retrieve()
                .toBodilessEntity();

        assertThat(response.getStatusCode().value()).isEqualTo(400);
    }

    @Test
    void resetRestoresNormalAnswers() {
        setFaults("{\"errorRate\":1.0,\"delayMs\":0}");
        reset();

        assertThat(stock().getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void everyApiResponseCarriesTheVersion() {
        assertThat(stock().getHeaders().getFirst("X-Inventory-Version")).isEqualTo("v2");
    }

    @Test
    void reservationAttemptsAreCountedEvenWhenTheFaultAnswers() {
        double before = received();
        setFaults("{\"errorRate\":1.0,\"delayMs\":0}");

        var response = api.post()
                .uri("/api/reservations")
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"orderId\":\"" + UUID.randomUUID() + "\",\"lines\":[{\"sku\":\"ANVIL-01\",\"quantity\":1}]}")
                .retrieve()
                .toBodilessEntity();

        assertThat(response.getStatusCode().value()).isEqualTo(503);
        assertThat(received()).isEqualTo(before + 1);
    }

    private void setFaults(String json) {
        var response = management
                .post()
                .uri("/actuator/faults")
                .contentType(MediaType.APPLICATION_JSON)
                .body(json)
                .retrieve()
                .toBodilessEntity();
        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
    }

    private ResponseEntity<String> stock() {
        return api.get()
                .uri("/api/stock/ANVIL-01")
                .header("API-Version", "2")
                .retrieve()
                .toEntity(String.class);
    }

    private double received() {
        var counter = meters.find("inventory.reservations.received")
                .tag("version", "v2")
                .counter();
        return counter == null ? 0 : counter.count();
    }
}
