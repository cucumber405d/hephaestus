package de.ibikus.appa.hephaestus.polyglot.basket.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class QuantityChangeTest {

    @ParameterizedTest
    @ValueSource(ints = {0, 1000, -1000, Integer.MAX_VALUE, Integer.MIN_VALUE})
    void impossibleChangeIsRejected(int delta) {
        assertThatThrownBy(() -> new QuantityChange(UUID.randomUUID(), delta))
                .isInstanceOf(InvalidQuantityException.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, -1, 999, -999})
    void possibleChangeIsAccepted(int delta) {
        assertThat(new QuantityChange(UUID.randomUUID(), delta).delta()).isEqualTo(delta);
    }
}
