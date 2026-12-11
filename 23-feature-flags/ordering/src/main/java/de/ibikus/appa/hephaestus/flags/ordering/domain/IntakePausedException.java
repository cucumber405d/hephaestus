package de.ibikus.appa.hephaestus.flags.ordering.domain;

/** Order intake is switched off by the ops flag (maps to 503 with Retry-After). */
public class IntakePausedException extends OrderingException {

    public IntakePausedException() {
        super("Order intake is paused; try again later");
    }
}
