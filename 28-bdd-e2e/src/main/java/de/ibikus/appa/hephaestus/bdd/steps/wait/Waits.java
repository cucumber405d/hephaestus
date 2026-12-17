package de.ibikus.appa.hephaestus.bdd.steps.wait;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.awaitility.Awaitility;
import org.awaitility.core.ConditionTimeoutException;

/**
 * Waiting for a condition; on timeout the message names what was awaited and the last value seen, or the last
 * exception when every probe failed.
 */
public final class Waits {

    private Waits() {}

    public static <T> T until(String what, Duration timeout, Supplier<T> probe, Predicate<T> done) {
        AtomicReference<T> last = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        try {
            Awaitility.await(what)
                    .atMost(timeout)
                    .pollInterval(Duration.ofSeconds(2))
                    .pollDelay(Duration.ZERO)
                    .ignoreExceptions()
                    .until(() -> {
                        T value;
                        try {
                            value = probe.get();
                        } catch (RuntimeException | AssertionError e) {
                            failure.set(e);
                            throw e;
                        }
                        last.set(value);
                        return done.test(value);
                    });
            return last.get();
        } catch (ConditionTimeoutException e) {
            throw new AssertionError(what + ": not reached within " + timeout.toSeconds() + " s; last seen: "
                    + describe(last.get(), failure.get()));
        }
    }

    private static String describe(Object value, Throwable failure) {
        if (value != null) {
            return value.toString();
        }
        return failure == null
                ? "nothing (every probe failed)"
                : "nothing (every probe failed; the last with "
                        + failure.getClass().getSimpleName() + ": " + failure.getMessage() + ")";
    }
}
