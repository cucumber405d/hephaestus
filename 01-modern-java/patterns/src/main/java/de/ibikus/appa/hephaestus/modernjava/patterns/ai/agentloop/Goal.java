package de.ibikus.appa.hephaestus.modernjava.patterns.ai.agentloop;

/** What shall be, not how to get there. Whether it is reached is measured, nobody asks the model. */
public record Goal(int from, int to) {

    public Goal {
        if (from > to) {
            throw new IllegalArgumentException("From " + from + " to " + to);
        }
    }

    boolean reachedAt(int celsius) {
        return from <= celsius && celsius <= to;
    }
}
