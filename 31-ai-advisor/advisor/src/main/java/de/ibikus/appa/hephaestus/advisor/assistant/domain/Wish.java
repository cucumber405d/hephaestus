package de.ibikus.appa.hephaestus.advisor.assistant.domain;

/** The model has understood that the customer wants to buy. It is a wish, not an order: a person confirms it. */
public record Wish(String itemId, int quantity) {}
