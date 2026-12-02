package de.ibikus.appa.hephaestus.mesh.ordering.adapter.out.inventory;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Mode r4j: the same numbers as the mesh route of 19 (3 attempts, 1 s per attempt, only 503 / connection failures /
 * timeouts retried), so the drills compare mechanisms, not settings.
 */
@ConfigurationProperties("ordering.inventory")
record InventoryResilienceProperties(
        @DefaultValue("none") Resilience resilience,
        @DefaultValue("1s") Duration attemptTimeout,
        @DefaultValue("3") int maxAttempts,
        @DefaultValue("100ms") Duration retryWait,
        @DefaultValue("2.0") double retryMultiplier,
        @DefaultValue("0.5") double retryJitter,
        @DefaultValue("20") int circuitWindow,
        @DefaultValue("10") int circuitMinimumCalls,
        @DefaultValue("50") float circuitFailureRate,
        @DefaultValue("10s") Duration circuitOpenFor,
        @DefaultValue("3") int circuitHalfOpenCalls,
        @DefaultValue("true") boolean circuitBreaker) {

    enum Resilience {
        NONE,
        R4J
    }

    /** The defaults above in mode r4j (for tests without a Spring context). */
    static InventoryResilienceProperties defaults() {
        return new InventoryResilienceProperties(
                Resilience.R4J,
                Duration.ofSeconds(1),
                3,
                Duration.ofMillis(100),
                2.0,
                0.5,
                20,
                10,
                50f,
                Duration.ofSeconds(10),
                3,
                true);
    }

    /**
     * Retries only (drill 6 counts the retry storm of two layers; env ORDERING_INVENTORY_CIRCUITBREAKER=false). A
     * minimum number of calls cannot switch the breaker off: Resilience4j caps it at the window size.
     */
    InventoryResilienceProperties withoutCircuitBreaker() {
        return new InventoryResilienceProperties(
                resilience,
                attemptTimeout,
                maxAttempts,
                retryWait,
                retryMultiplier,
                retryJitter,
                circuitWindow,
                circuitMinimumCalls,
                circuitFailureRate,
                circuitOpenFor,
                circuitHalfOpenCalls,
                false);
    }
}
