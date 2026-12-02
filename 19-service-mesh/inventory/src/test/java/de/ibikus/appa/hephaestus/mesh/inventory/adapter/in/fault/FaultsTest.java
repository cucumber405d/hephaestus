package de.ibikus.appa.hephaestus.mesh.inventory.adapter.in.fault;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class FaultsTest {

    @Test
    void noFaultsByDefault() {
        var faults = new Faults(new Random(42));

        assertThat(faults.settings()).isEqualTo(new FaultSettings(0.0, 0));
        assertThat(IntStream.range(0, 1000).filter(i -> faults.shouldFail()).count())
                .isZero();
        assertThat(faults.delay()).isEqualTo(Duration.ZERO);
    }

    @Test
    void errorRateOneAlwaysFails() {
        var faults = new Faults(new Random(42));
        faults.set(new FaultSettings(1.0, 0));

        assertThat(IntStream.range(0, 1000).filter(i -> faults.shouldFail()).count())
                .isEqualTo(1000);
    }

    @Test
    void errorRateIsAFractionOfRequests() {
        var faults = new Faults(new Random(42));
        faults.set(new FaultSettings(0.3, 0));

        assertThat(IntStream.range(0, 1000).filter(i -> faults.shouldFail()).count())
                .isBetween(255L, 345L);
    }

    @Test
    void delayIsReported() {
        var faults = new Faults(new Random(42));
        faults.set(new FaultSettings(0.0, 200));

        assertThat(faults.delay()).isEqualTo(Duration.ofMillis(200));
    }

    @Test
    void resetClearsEverything() {
        var faults = new Faults(new Random(42));
        faults.set(new FaultSettings(1.0, 3000));

        faults.reset();

        assertThat(faults.settings()).isEqualTo(new FaultSettings(0.0, 0));
    }

    @Test
    void settingsOutOfRangeAreRejected() {
        assertThatThrownBy(() -> new FaultSettings(1.5, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FaultSettings(-0.1, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FaultSettings(0.0, -1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FaultSettings(0.0, 30_001)).isInstanceOf(IllegalArgumentException.class);
    }
}
