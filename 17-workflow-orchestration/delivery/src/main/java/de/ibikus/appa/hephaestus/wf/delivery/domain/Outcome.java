package de.ibikus.appa.hephaestus.wf.delivery.domain;

/** The answer of scheduling: done, refused (no courier), or blocked (a cancel for this order came first). */
public enum Outcome {
    SCHEDULED,
    FAILED,
    BLOCKED
}
