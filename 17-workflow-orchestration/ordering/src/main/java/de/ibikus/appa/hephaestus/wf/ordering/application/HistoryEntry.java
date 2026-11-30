package de.ibikus.appa.hephaestus.wf.ordering.application;

import java.time.Instant;

/** One line of an order's history. */
public record HistoryEntry(Instant at, String entry) {}
