package de.ibikus.appa.hephaestus.wf.inventory.adapter.in.admin;

import java.util.Set;

/**
 * Experiment levers: refuse the step for some customers, fail the next calls technically (Temporal retries them),
 * or slow every call down.
 */
public record Faults(Set<String> failCustomers, int transientFailures, long delayMs) {

    public static final Faults NONE = new Faults(Set.of(), 0, 0);

    public Faults {
        failCustomers = failCustomers == null ? Set.of() : Set.copyOf(failCustomers);
        if (transientFailures < 0 || transientFailures > 100) {
            throw new IllegalArgumentException("transientFailures within 0..100");
        }
        if (delayMs < 0 || delayMs > 60_000) {
            throw new IllegalArgumentException("delayMs within 0..60000");
        }
    }
}
