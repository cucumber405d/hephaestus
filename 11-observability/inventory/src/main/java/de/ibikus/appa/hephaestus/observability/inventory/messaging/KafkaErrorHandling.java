package de.ibikus.appa.hephaestus.observability.inventory.messaging;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.BackOff;
import org.springframework.util.backoff.ExponentialBackOff;

/**
 * A failing message is retried until it succeeds: 1 s, doubling, at most 30 s apart, without a limit. The saga sends
 * business failures as messages, so an exception here is technical (database down or failing over, pool exhausted)
 * and passes; skipping the record would lose a step or a compensation for good (at-least-once plus idempotent
 * handlers, ADR-0001/0003). The partition waits meanwhile. Unreadable messages (IllegalArgumentException) are
 * skipped at once: no retry can read them (09 showed the DLT for those).
 */
@Configuration(proxyBeanMethods = false)
class KafkaErrorHandling {

    static final long INITIAL_INTERVAL_MS = 1_000;
    static final long MAX_INTERVAL_MS = 30_000;

    @Bean
    CommonErrorHandler errorHandler() {
        var handler = new DefaultErrorHandler(retryUntilSuccess());
        handler.addNotRetryableExceptions(IllegalArgumentException.class);
        return handler;
    }

    static BackOff retryUntilSuccess() {
        var backOff = new ExponentialBackOff(INITIAL_INTERVAL_MS, 2.0);
        backOff.setMaxInterval(MAX_INTERVAL_MS);
        return backOff; // no max elapsed time and no max attempts: never gives up
    }
}
