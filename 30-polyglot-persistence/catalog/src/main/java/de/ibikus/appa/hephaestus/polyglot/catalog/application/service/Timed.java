package de.ibikus.appa.hephaestus.polyglot.catalog.application.service;

import java.util.function.Supplier;

/**
 * A result with the time the store needed for it, in microseconds: from the call of the port to its return, including
 * the commit. The duels compare this time, so HTTP and JSON, equal for both stores, do not blur the difference.
 */
public record Timed<T>(T value, long micros) {

    static <T> Timed<T> of(Supplier<T> storeCall) {
        long start = System.nanoTime();
        var value = storeCall.get();
        return new Timed<>(value, (System.nanoTime() - start) / 1_000);
    }
}
