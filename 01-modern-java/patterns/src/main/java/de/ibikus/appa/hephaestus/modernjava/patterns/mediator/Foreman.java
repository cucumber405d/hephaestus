package de.ibikus.appa.hephaestus.modernjava.patterns.mediator;

import java.util.ArrayDeque;
import java.util.Queue;

/**
 * Shares the anvils among the smiths. The rule "who is next" lives here only: a smith talks to the foreman and never
 * to another smith. Not thread-safe: the example is about who knows whom.
 */
public final class Foreman {

    private final Queue<Smith> waiting = new ArrayDeque<>();
    private int freeAnvils;

    public Foreman(int anvils) {
        this.freeAnvils = anvils;
    }

    // tag::foreman[]
    void anvilWanted(Smith smith) {
        if (freeAnvils > 0) {
            freeAnvils--;
            smith.anvilAssigned();
        } else {
            waiting.add(smith);
        }
    }

    void anvilReturned() {
        Smith next = waiting.poll();
        if (next != null) {
            next.anvilAssigned();
        } else {
            freeAnvils++;
        }
    }
    // end::foreman[]
}
