package de.ibikus.appa.hephaestus.restservice.catalog.application.port.in;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.ibikus.appa.hephaestus.restservice.catalog.domain.InvalidValueException;
import org.junit.jupiter.api.Test;

class IdempotencyKeyTest {

    @Test
    void keyAtTheLimitIsAccepted() {
        assertThat(new IdempotencyKey("k".repeat(IdempotencyKey.MAX_LENGTH)).value())
                .hasSize(IdempotencyKey.MAX_LENGTH);
    }

    @Test
    void keyAboveTheLimitOrBlankIsRejected() {
        assertThatThrownBy(() -> new IdempotencyKey("k".repeat(IdempotencyKey.MAX_LENGTH + 1)))
                .isInstanceOf(InvalidValueException.class);
        assertThatThrownBy(() -> new IdempotencyKey(" ")).isInstanceOf(InvalidValueException.class);
    }
}
