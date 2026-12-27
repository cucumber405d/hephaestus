package de.ibikus.appa.hephaestus.modernjava.patterns.contentrouter;

import de.ibikus.appa.hephaestus.modernjava.java16.Money;

/** What travels through the channels; the router reads it and never changes it. */
public record OrderMessage(String orderId, String customer, int pieces, boolean express, Money total) {}
