package de.ibikus.appa.hephaestus.polyglot.catalog.domain;

import java.time.Instant;

/** The price an item has had since a moment. */
public record PriceChange(Money price, Instant at) {}
