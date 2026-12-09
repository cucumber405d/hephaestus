package de.ibikus.appa.hephaestus.observability.inventory.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.util.backoff.BackOffExecution;

class KafkaErrorHandlingTest {

    @Test
    void retriesATechnicalFailureForeverWithACappedInterval() {
        var execution = KafkaErrorHandling.retryUntilSuccess().start();

        assertThat(execution.nextBackOff()).isEqualTo(KafkaErrorHandling.INITIAL_INTERVAL_MS);
        long interval = 0;
        for (int attempt = 2; attempt <= 1_000; attempt++) { // far beyond any database failover
            interval = execution.nextBackOff();
            assertThat(interval).isNotEqualTo(BackOffExecution.STOP);
        }
        assertThat(interval).isEqualTo(KafkaErrorHandling.MAX_INTERVAL_MS);
    }
}
