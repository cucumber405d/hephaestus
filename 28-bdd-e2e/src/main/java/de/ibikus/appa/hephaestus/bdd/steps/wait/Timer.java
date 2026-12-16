package de.ibikus.appa.hephaestus.bdd.steps.wait;

import java.time.Duration;
import java.util.function.Supplier;

/** Measures one call only — not the Cucumber step around it. */
public final class Timer {

    private Timer() {}

    public record Timed<T>(T value, Duration duration) {}

    public static <T> Timed<T> time(Supplier<T> call) {
        long start = System.nanoTime();
        T value = call.get();
        return new Timed<>(value, Duration.ofNanos(System.nanoTime() - start));
    }
}
