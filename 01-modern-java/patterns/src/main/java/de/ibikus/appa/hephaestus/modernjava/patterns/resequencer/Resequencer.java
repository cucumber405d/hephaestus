package de.ibikus.appa.hephaestus.modernjava.patterns.resequencer;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Passes on numbered messages (1, 2, 3, ...) in the order of their numbers. What comes too early waits, but only
 * within a window: a lost message stops everything behind it, and without a limit the waiting ones would fill the
 * memory. One thread uses it.
 */
public final class Resequencer<M> {

    private final int window;
    private final Consumer<? super M> next;
    private final Map<Long, M> waiting = new HashMap<>();
    private long expected = 1;

    public Resequencer(int window, Consumer<? super M> next) {
        this.window = window;
        this.next = next;
    }

    /** {@code false}: too far ahead, not taken; the sender has to deliver the message again later. */
    public boolean accept(long number, M message) {
        if (number - expected >= window) {
            return false;
        }
        if (number >= expected) { // otherwise a repetition of something passed on already
            waiting.putIfAbsent(number, message);
        }
        while (waiting.containsKey(expected)) {
            next.accept(waiting.get(expected)); // on a failure the message stays and can be delivered again
            waiting.remove(expected);
            expected++;
        }
        return true;
    }
}
