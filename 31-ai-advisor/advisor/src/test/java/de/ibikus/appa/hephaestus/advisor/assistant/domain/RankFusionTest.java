package de.ibikus.appa.hephaestus.advisor.assistant.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class RankFusionTest {

    @Test
    void whatBothListsNameComesFirst() {
        assertThat(RankFusion.merge(List.of(List.of("a", "b", "c"), List.of("d", "b")), 10))
                .extracting(RankFusion.Ranked::value)
                .containsExactly("b", "a", "d", "c");
    }

    @Test
    void keepsAtMostTheLimit() {
        assertThat(RankFusion.merge(List.of(List.of("a", "b", "c")), 2)).hasSize(2);
        assertThat(RankFusion.merge(List.of(List.of(), List.of()), 2)).isEmpty();
    }
}
