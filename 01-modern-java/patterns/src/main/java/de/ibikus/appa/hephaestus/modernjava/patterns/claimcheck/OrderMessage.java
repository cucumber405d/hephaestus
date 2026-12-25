package de.ibikus.appa.hephaestus.modernjava.patterns.claimcheck;

/** What goes through the channel: small, whatever the size of the drawing. */
public record OrderMessage(String orderId, Claim drawing) {}
