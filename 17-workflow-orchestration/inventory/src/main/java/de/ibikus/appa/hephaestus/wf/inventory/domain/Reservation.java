package de.ibikus.appa.hephaestus.wf.inventory.domain;

/** A reservation's outcome; {@code missingSku} names the first short article when it is known (first attempt). */
public record Reservation(Outcome outcome, String missingSku) {}
