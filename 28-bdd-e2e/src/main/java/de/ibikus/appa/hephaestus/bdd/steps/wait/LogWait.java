package de.ibikus.appa.hephaestus.bdd.steps.wait;

import java.time.Duration;
import java.util.Arrays;
import java.util.function.Supplier;

/** Waiting for a line in a log; on timeout the message carries the last lines read. */
public final class LogWait {

    private LogWait() {}

    public static void until(String what, Duration timeout, Supplier<String> logs, String needle) {
        try {
            Waits.until(what, timeout, logs, text -> text != null && text.contains(needle));
        } catch (AssertionError e) {
            String last;
            try {
                last = tail(logs.get(), 5);
            } catch (RuntimeException unreadable) {
                last = "(logs unreadable: " + unreadable.getMessage() + ")";
            }
            throw new AssertionError(
                    what + ": '" + needle + "' not logged within " + timeout.toSeconds() + " s; last lines:\n" + last);
        }
    }

    static String tail(String text, int lines) {
        if (text == null || text.isBlank()) {
            return "(empty)";
        }
        String[] all = text.strip().split("\\R");
        return String.join("\n", Arrays.copyOfRange(all, Math.max(0, all.length - lines), all.length));
    }
}
