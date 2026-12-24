package de.ibikus.appa.hephaestus.modernjava.patterns.memento;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import org.junit.jupiter.api.Test;

class BladeDesignTest {

    private final BladeDesign design = new BladeDesign(90);

    @Test
    void undoGoesBackStepByStep() {
        var history = new ArrayDeque<BladeDesign.Snapshot>();
        history.push(design.save());
        design.engrave("Hephaestus");
        history.push(design.save());
        design.engrave("No. 7");
        design.resize(70);

        design.restore(history.pop());
        assertThat(design).hasToString("90 cm [Hephaestus]");

        design.restore(history.pop());
        assertThat(design).hasToString("90 cm []");
    }

    @Test
    void theSameSnapshotCanBeRestoredTwice() {
        var saved = design.save();
        design.restore(saved);
        design.engrave("scratch");

        design.restore(saved);

        assertThat(design).hasToString("90 cm []");
    }

    @Test
    void theSnapshotShowsNothingOfTheDesign() {
        design.engrave("secret");
        var saved = design.save();

        assertThat(BladeDesign.Snapshot.class.getMethods()).isEmpty();
        assertThat(Modifier.isPrivate(saved.getClass().getModifiers())).isTrue();
        assertThat(saved.toString()).doesNotContain("secret", "90");
    }
}
