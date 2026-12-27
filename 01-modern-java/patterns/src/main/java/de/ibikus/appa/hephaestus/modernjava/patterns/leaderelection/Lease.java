package de.ibikus.appa.hephaestus.modernjava.patterns.leaderelection;

import java.time.Instant;

/** @param token grows with every change of the leader, so that late orders of a former one can be recognised */
public record Lease(String holder, Instant until, long token) {}
