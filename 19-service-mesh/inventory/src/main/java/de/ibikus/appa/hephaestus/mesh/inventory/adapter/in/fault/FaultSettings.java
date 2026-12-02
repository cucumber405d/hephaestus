package de.ibikus.appa.hephaestus.mesh.inventory.adapter.in.fault;

/**
 * What this pod does wrong on purpose: answer a share of API calls with 503 and/or hold every call for a while.
 *
 * @param errorRate share of API calls answered with 503, 0..1
 * @param delayMs pause before every API call is handled, 0..30000 ms
 */
public record FaultSettings(double errorRate, long delayMs) {

    static final long MAX_DELAY_MS = 30_000;

    public FaultSettings {
        if (!(errorRate >= 0.0 && errorRate <= 1.0)) {
            throw new IllegalArgumentException("errorRate must be within 0..1, got " + errorRate);
        }
        if (delayMs < 0 || delayMs > MAX_DELAY_MS) {
            throw new IllegalArgumentException("delayMs must be within 0.." + MAX_DELAY_MS + ", got " + delayMs);
        }
    }

    static FaultSettings none() {
        return new FaultSettings(0.0, 0);
    }
}
