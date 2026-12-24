package de.ibikus.appa.hephaestus.polyglot.search.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class FeedProgressTest {

    @Test
    void lagIsWhatIsStillToRead() {
        assertThat(new FeedProgress(Map.of(), Map.of(0, 5L)).lag()).isEqualTo(5);
        assertThat(new FeedProgress(Map.of(0, 3L, 1, 4L), Map.of(0, 5L, 1, 4L)).lag())
                .isEqualTo(2);
    }

    @Test
    void onePartitionAheadDoesNotMakeUpForAnotherBehind() {
        var progress = new FeedProgress(Map.of(0, 9L, 1, 1L), Map.of(0, 9L, 1, 5L));

        assertThat(progress.reached(Map.of(0, 5L, 1, 5L))).isFalse();
        assertThat(progress.reached(Map.of(0, 5L, 1, 1L))).isTrue();
    }
}
