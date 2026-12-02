package de.ibikus.appa.hephaestus.mesh.ordering.adapter.out.inventory;

import de.ibikus.appa.hephaestus.mesh.ordering.application.port.out.InventoryPort;
import de.ibikus.appa.hephaestus.mesh.ordering.domain.InventoryUnavailableException;
import de.ibikus.appa.hephaestus.mesh.ordering.domain.OrderLine;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.core.IntervalFunction;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

/**
 * Mode r4j: Resilience4j around the HTTP adapter. The circuit breaker is outside the retry, so it counts one logical
 * call per reservation; only "Inventory cannot answer now" (503, connection failure, timeout) is retried - business
 * answers (409, 422) and other server errors go straight back. Reservations are idempotent per order id, which is
 * what makes the retry safe at all.
 */
class ResilientInventoryClient implements InventoryPort {

    private final InventoryPort delegate;
    private final Retry retry;
    private final CircuitBreaker circuitBreaker; // null: retries only (drill 6)

    ResilientInventoryClient(InventoryPort delegate, InventoryResilienceProperties properties) {
        this.delegate = delegate;
        this.retry = Retry.of(
                "inventory",
                RetryConfig.custom()
                        .maxAttempts(properties.maxAttempts())
                        .intervalFunction(IntervalFunction.ofExponentialRandomBackoff(
                                properties.retryWait(), properties.retryMultiplier(), properties.retryJitter()))
                        .retryOnException(ResilientInventoryClient::cannotAnswerNow)
                        .build());
        this.circuitBreaker = !properties.circuitBreaker()
                ? null
                : CircuitBreaker.of(
                        "inventory",
                        CircuitBreakerConfig.custom()
                                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                                .slidingWindowSize(properties.circuitWindow())
                                .minimumNumberOfCalls(properties.circuitMinimumCalls())
                                .failureRateThreshold(properties.circuitFailureRate())
                                .waitDurationInOpenState(properties.circuitOpenFor())
                                .permittedNumberOfCallsInHalfOpenState(properties.circuitHalfOpenCalls())
                                .recordException(e -> e instanceof InventoryUnavailableException)
                                .build());
    }

    @Override
    public UUID reserve(UUID orderId, List<OrderLine> lines) {
        return protect(() -> delegate.reserve(orderId, lines));
    }

    @Override
    public int available(String sku) {
        return protect(() -> delegate.available(sku));
    }

    private <T> T protect(Supplier<T> call) {
        var retried = Retry.decorateSupplier(retry, call);
        try {
            return circuitBreaker == null
                    ? retried.get()
                    : CircuitBreaker.decorateSupplier(circuitBreaker, retried).get();
        } catch (CallNotPermittedException e) {
            throw new InventoryUnavailableException("Inventory circuit is open", e);
        }
    }

    /** 503, connection refused or reset, connect or read timeout; not 500 (a bug does not heal by asking again). */
    static boolean cannotAnswerNow(Throwable e) {
        if (!(e instanceof InventoryUnavailableException)) {
            return false;
        }
        var cause = e.getCause();
        return cause instanceof ResourceAccessException
                || (cause instanceof HttpServerErrorException server
                        && server.getStatusCode().value() == 503);
    }
}
