package de.ibikus.appa.hephaestus.modernjava.patterns.prototype;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class BladeSpecTest {

    private static final BladeSpec SAMPLE = new BladeSpec("C60", 90, "oak", List.of("Hephaestus"));

    @Test
    void theCopyDiffersOnlyInWhatWasChanged() {
        assertThat(SAMPLE.withLengthCm(70)).isEqualTo(new BladeSpec("C60", 70, "oak", List.of("Hephaestus")));
        assertThat(SAMPLE.withEngraving("No. 7"))
                .isEqualTo(new BladeSpec("C60", 90, "oak", List.of("Hephaestus", "No. 7")));
    }

    @Test
    void theSampleStaysAsItWas() {
        SAMPLE.withLengthCm(70).withEngraving("No. 7");

        assertThat(SAMPLE).isEqualTo(new BladeSpec("C60", 90, "oak", List.of("Hephaestus")));
    }

    @Test
    void unchangedPartsAreSharedBecauseNobodyCanChangeThem() {
        assertThat(SAMPLE.withLengthCm(70).engravings()).isSameAs(SAMPLE.engravings());
    }

    @Test
    void aListChangedLaterDoesNotReachTheSample() {
        var engravings = new ArrayList<>(List.of("Hephaestus"));
        var spec = new BladeSpec("C60", 90, "oak", engravings);

        engravings.add("scratch");

        assertThat(spec.engravings()).containsExactly("Hephaestus");
    }
}
