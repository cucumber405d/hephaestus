package de.ibikus.appa.hephaestus.wf.ordering.domain;

/** Where an order stands: the saga, then the receipt. */
public enum Status {
    PENDING,
    CONFIRMED,
    REJECTED,
    CANCELLED,
    RECEIVED,
    CLOSED
}
