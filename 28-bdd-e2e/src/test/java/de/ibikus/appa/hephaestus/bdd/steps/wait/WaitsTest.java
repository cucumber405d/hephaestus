package de.ibikus.appa.hephaestus.bdd.steps.wait;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class WaitsTest {

    @Test
    void aTimeoutAfterFailingProbesNamesTheLastFailure() {
        assertThatThrownBy(() -> Waits.until(
                        "portal",
                        Duration.ofSeconds(1),
                        () -> {
                            throw new IllegalStateException("guest token refused: 415");
                        },
                        v -> true))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("portal: not reached within 1 s")
                .hasMessageContaining("every probe failed")
                .hasMessageContaining("IllegalStateException: guest token refused: 415");
    }

    @Test
    void aTimeoutAfterAValueNamesTheValue() {
        assertThatThrownBy(() -> Waits.until("count", Duration.ofSeconds(1), () -> 3, v -> v > 5))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("last seen: 3");
    }
}
