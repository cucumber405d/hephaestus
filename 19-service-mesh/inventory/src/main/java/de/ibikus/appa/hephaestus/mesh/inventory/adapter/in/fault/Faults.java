package de.ibikus.appa.hephaestus.mesh.inventory.adapter.in.fault;

import java.time.Duration;
import java.util.random.RandomGenerator;

/** The current fault settings of this pod; read on every API call, changed by the actuator endpoint. */
public class Faults {

    private final RandomGenerator random;
    private volatile FaultSettings settings = FaultSettings.none();

    public Faults(RandomGenerator random) {
        this.random = random;
    }

    public FaultSettings settings() {
        return settings;
    }

    public void set(FaultSettings settings) {
        this.settings = settings;
    }

    public void reset() {
        settings = FaultSettings.none();
    }

    /** Whether this call is one of the failing share. */
    public boolean shouldFail() {
        double rate = settings.errorRate();
        return rate > 0.0 && (rate >= 1.0 || random.nextDouble() < rate);
    }

    public Duration delay() {
        return Duration.ofMillis(settings.delayMs());
    }
}
