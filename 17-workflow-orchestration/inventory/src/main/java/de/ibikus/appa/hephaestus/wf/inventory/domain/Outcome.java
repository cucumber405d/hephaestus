package de.ibikus.appa.hephaestus.wf.inventory.domain;

/** The answer of a reservation: done, refused (not enough stock), or blocked (a release for this order came first). */
public enum Outcome {
    RESERVED,
    UNAVAILABLE,
    BLOCKED
}
