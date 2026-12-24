package de.ibikus.appa.hephaestus.advisor.assistant.domain;

import java.math.BigDecimal;

/** An item as the workshop has described it; the price is in euros. */
public record ItemFact(String id, String name, String description, BigDecimal price, int stock) {}
