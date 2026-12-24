package de.ibikus.appa.hephaestus.polyglot.search.application.service;

import java.util.function.Supplier;

/** A result with the time the store needed for it, in microseconds; measured like in the catalog, for the duels. */
public record Timed<T>(T value, long micros) {

    static <T> Timed<T> of(Supplier<T> storeCall) {
        long start = System.nanoTime();
        var value = storeCall.get();
        return new Timed<>(value, (System.nanoTime() - start) / 1_000);
    }
}
