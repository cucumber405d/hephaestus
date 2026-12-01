package de.ibikus.appa.hephaestus.wf.payment.domain;

/** The answer of a reservation: done, refused (limit), or blocked (a refund for this order came first). */
public enum Outcome {
    RESERVED,
    DECLINED,
    BLOCKED
}
