package de.ibikus.appa.hephaestus.modernjava.patterns.resequencer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ResequencerTest {

    private final List<String> done = new ArrayList<>();
    private final Resequencer<String> steps = new Resequencer<>(3, done::add);

    @Test
    void stepsThatArriveMixedUpAreDoneInOrder() {
        steps.accept(3, "harden");
        steps.accept(2, "forge");
        assertThat(done).isEmpty();

        steps.accept(1, "heat");
        steps.accept(4, "grind");

        assertThat(done).containsExactly("heat", "forge", "harden", "grind");
    }

    @Test
    void whatIsInOrderDoesNotWait() {
        steps.accept(1, "heat");
        steps.accept(3, "harden");

        assertThat(done).containsExactly("heat");
    }

    @Test
    void aRepeatedStepIsDoneOnce() {
        steps.accept(2, "forge");
        assertThat(steps.accept(2, "forge")).isTrue();
        steps.accept(1, "heat");
        assertThat(steps.accept(1, "heat")).isTrue();
        assertThat(steps.accept(2, "forge")).isTrue();

        assertThat(done).containsExactly("heat", "forge");
    }

    /** One lost message must not fill the memory with everything that comes after it. */
    @Test
    void behindAGapOnlyTheWindowIsKept() {
        assertThat(steps.accept(3, "harden")).isTrue();
        assertThat(steps.accept(4, "grind")).isFalse();

        steps.accept(1, "heat");
        assertThat(steps.accept(4, "grind")).isTrue();
        steps.accept(2, "forge");

        assertThat(done).containsExactly("heat", "forge", "harden", "grind");
    }

    @Test
    void aStepThatFailedIsNotSkipped() {
        var broken = new ArrayList<>(List.of("forge"));
        var fragile = new Resequencer<String>(3, step -> {
            if (broken.remove(step)) {
                throw new IllegalStateException("the hammer broke");
            }
            done.add(step);
        });
        fragile.accept(3, "harden");
        fragile.accept(1, "heat");

        assertThatThrownBy(() -> fragile.accept(2, "forge")).isInstanceOf(IllegalStateException.class);
        fragile.accept(2, "forge");

        assertThat(done).containsExactly("heat", "forge", "harden");
    }
}
