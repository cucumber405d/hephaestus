package de.ibikus.appa.hephaestus.mesh.ordering.adapter.out.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.ibikus.appa.hephaestus.mesh.ordering.StubInventoryServer;
import de.ibikus.appa.hephaestus.mesh.ordering.StubInventoryServer.Answer;
import de.ibikus.appa.hephaestus.mesh.ordering.domain.InsufficientStockException;
import de.ibikus.appa.hephaestus.mesh.ordering.domain.InventoryUnavailableException;
import de.ibikus.appa.hephaestus.mesh.ordering.domain.OrderLine;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

/** Resilience4j around the real HTTP adapter against a stub Inventory: what is retried, how often, when it stops. */
class ResilientInventoryClientTest {

    private static final List<OrderLine> ONE_ANVIL = List.of(new OrderLine("ANVIL-01", 1));
    private static final Answer UNAVAILABLE = Answer.problem(503, "{\"type\":\"injected-fault\"}");
    private static final Answer CONFLICT =
            Answer.problem(409, "{\"type\":\"insufficient-stock\",\"sku\":\"ANVIL-01\",\"available\":0}");

    private StubInventoryServer inventory;

    @BeforeEach
    void start() throws Exception {
        inventory = new StubInventoryServer();
    }

    @AfterEach
    void stop() {
        inventory.close();
    }

    @Test
    void r4jRetriesUntilSuccess() {
        inventory.answerInTurn("/api/reservations", UNAVAILABLE, UNAVAILABLE, created());

        var id = r4j().reserve(UUID.randomUUID(), ONE_ANVIL);

        assertThat(id).isNotNull();
        assertThat(inventory.requestCount()).isEqualTo(3);
    }

    @Test
    void r4jGivesUpAfterThreeAttempts() {
        inventory.answer("/api/reservations", UNAVAILABLE);

        assertThatThrownBy(() -> r4j().reserve(UUID.randomUUID(), ONE_ANVIL))
                .isInstanceOf(InventoryUnavailableException.class);
        assertThat(inventory.requestCount()).isEqualTo(3);
    }

    @Test
    void r4jDoesNotRetryConflict() {
        inventory.answer("/api/reservations", CONFLICT);

        assertThatThrownBy(() -> r4j().reserve(UUID.randomUUID(), ONE_ANVIL))
                .isInstanceOf(InsufficientStockException.class);
        assertThat(inventory.requestCount()).isEqualTo(1);
    }

    @Test
    void r4jDoesNotRetryAServerError() {
        inventory.answer("/api/reservations", Answer.problem(500, "{\"type\":\"internal-error\"}"));

        assertThatThrownBy(() -> r4j().reserve(UUID.randomUUID(), ONE_ANVIL))
                .isInstanceOf(InventoryUnavailableException.class);
        assertThat(inventory.requestCount()).isEqualTo(1);
    }

    @Test
    void r4jOpensCircuit() {
        inventory.answer("/api/reservations", UNAVAILABLE);
        var client = r4j();
        for (int i = 0; i < 10; i++) {
            assertThatThrownBy(() -> client.reserve(UUID.randomUUID(), ONE_ANVIL))
                    .isInstanceOf(InventoryUnavailableException.class);
        }
        int before = inventory.requestCount();

        assertThatThrownBy(() -> client.reserve(UUID.randomUUID(), ONE_ANVIL))
                .isInstanceOf(InventoryUnavailableException.class);
        assertThat(inventory.requestCount()).isEqualTo(before);
    }

    /** Drill 6 measures the retry storm of both layers: without a circuit breaker every call keeps all 3 attempts. */
    @Test
    void r4jWithoutCircuitBreakerKeepsRetrying() {
        inventory.answer("/api/reservations", UNAVAILABLE);
        var resilience = InventoryResilienceProperties.defaults().withoutCircuitBreaker();
        var client = new ResilientInventoryClient(adapter(resilience.attemptTimeout()), resilience);
        for (int i = 0; i < 10; i++) {
            assertThatThrownBy(() -> client.reserve(UUID.randomUUID(), ONE_ANVIL))
                    .isInstanceOf(InventoryUnavailableException.class);
        }
        int before = inventory.requestCount();

        assertThatThrownBy(() -> client.reserve(UUID.randomUUID(), ONE_ANVIL))
                .isInstanceOf(InventoryUnavailableException.class);
        assertThat(inventory.requestCount()).isEqualTo(before + 3);
    }

    @Test
    void r4jTimesOutPerAttempt() {
        inventory.answer("/api/reservations", created().delayedBy(Duration.ofSeconds(2)));

        long start = System.nanoTime();
        assertThatThrownBy(() -> r4j().reserve(UUID.randomUUID(), ONE_ANVIL))
                .isInstanceOf(InventoryUnavailableException.class);
        long millis = (System.nanoTime() - start) / 1_000_000;

        assertThat(inventory.requestCount()).isEqualTo(3);
        assertThat(millis).isLessThan(4_000);
    }

    @Test
    void noneModeDoesNotRetry() {
        inventory.answer("/api/reservations", UNAVAILABLE);
        var plain = adapter(Duration.ofSeconds(4));

        assertThatThrownBy(() -> plain.reserve(UUID.randomUUID(), ONE_ANVIL))
                .isInstanceOf(InventoryUnavailableException.class);
        assertThat(inventory.requestCount()).isEqualTo(1);
    }

    private ResilientInventoryClient r4j() {
        var resilience = InventoryResilienceProperties.defaults();
        return new ResilientInventoryClient(adapter(resilience.attemptTimeout()), resilience);
    }

    private InventoryHttpAdapter adapter(Duration readTimeout) {
        var properties = new InventoryClientProperties(inventory.url(), Duration.ofMillis(500), readTimeout);
        return new InventoryHttpAdapter(InventoryClientConfiguration.create(RestClient.builder(), properties));
    }

    private static Answer created() {
        return Answer.json(201, """
                {"id":"%s","orderId":"%s","lines":[{"sku":"ANVIL-01","quantity":1}],"createdAt":"2026-12-02T10:00:00Z"}""".formatted(UUID.randomUUID(), UUID.randomUUID()));
    }
}
