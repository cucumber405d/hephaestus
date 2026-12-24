package de.ibikus.appa.hephaestus.modernjava.patterns.mediator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Field;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class ForemanTest {

    private final Foreman foreman = new Foreman(1);
    private final Smith hans = new Smith("Hans", foreman);
    private final Smith greta = new Smith("Greta", foreman);
    private final Smith otto = new Smith("Otto", foreman);

    @Test
    void theAnvilGoesToTheNextWaitingSmith() {
        hans.startWork();
        greta.startWork();
        otto.startWork();
        assertThat(hans.atAnvil()).isTrue();
        assertThat(greta.atAnvil()).isFalse();

        hans.finishWork();
        assertThat(hans.atAnvil()).isFalse();
        assertThat(greta.atAnvil()).isTrue();
        assertThat(otto.atAnvil()).isFalse();

        greta.finishWork();
        assertThat(otto.atAnvil()).isTrue();
    }

    @Test
    void aFreeAnvilIsGivenAtOnce() {
        hans.startWork();
        hans.finishWork();

        greta.startWork();

        assertThat(greta.atAnvil()).isTrue();
    }

    @Test
    void aSmithWithoutAnAnvilHasNothingToFinish() {
        hans.startWork();

        assertThatThrownBy(greta::finishWork).isInstanceOf(IllegalStateException.class);
        assertThat(hans.atAnvil()).isTrue();
    }

    @Test
    void aSmithKnowsTheForemanAndNoOtherSmith() {
        assertThat(Arrays.stream(Smith.class.getDeclaredFields())
                        .filter(field -> !field.isSynthetic()) // JaCoCo adds one
                        .map(Field::getType))
                .containsExactlyInAnyOrder(String.class, Foreman.class, boolean.class);
    }
}
