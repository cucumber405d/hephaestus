package de.ibikus.appa.hephaestus.polyglot.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class AttributeFilterTest {

    @Test
    void unknownNameNeverReachesAStore() {
        var injection = "plates')::numeric or true --";

        assertThatThrownBy(() -> new AttributeFilter.Equal(injection, "x")).isInstanceOf(InvalidValueException.class);
        assertThatThrownBy(() -> new AttributeFilter.Range(injection, BigDecimal.ONE, null))
                .isInstanceOf(InvalidValueException.class);
    }

    @Test
    void rangeNeedsANumberAndABound() {
        assertThatThrownBy(() -> new AttributeFilter.Range("steel", BigDecimal.ONE, null))
                .isInstanceOf(InvalidValueException.class);
        assertThatThrownBy(() -> new AttributeFilter.Range("plates", null, null))
                .isInstanceOf(InvalidValueException.class);
        assertThatThrownBy(() -> new AttributeFilter.Range("plates", BigDecimal.TEN, BigDecimal.ONE))
                .isInstanceOf(InvalidValueException.class);
        assertThat(new AttributeFilter.Range("plates", BigDecimal.ZERO, BigDecimal.TEN).from())
                .isEqualByComparingTo("0");
    }

    @Test
    void hugeBoundIsRejected() {
        assertThatThrownBy(() -> new AttributeFilter.Range("plates", null, new BigDecimal("1E+999999999")))
                .isInstanceOf(InvalidValueException.class);
    }
}
