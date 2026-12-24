package de.ibikus.appa.hephaestus.polyglot.search.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class SearchQueryTest {

    @Test
    void textAndLimitHaveBounds() {
        assertThat(new SearchQuery("  Hammer ", null, 100).text()).isEqualTo("Hammer");
        assertThatThrownBy(() -> new SearchQuery("   ", null, 20)).isInstanceOf(InvalidQueryException.class);
        assertThatThrownBy(() -> new SearchQuery("x".repeat(201), null, 20)).isInstanceOf(InvalidQueryException.class);
        assertThatThrownBy(() -> new SearchQuery("Hammer", null, 0)).isInstanceOf(InvalidQueryException.class);
        assertThatThrownBy(() -> new SearchQuery("Hammer", null, 101)).isInstanceOf(InvalidQueryException.class);
    }
}
