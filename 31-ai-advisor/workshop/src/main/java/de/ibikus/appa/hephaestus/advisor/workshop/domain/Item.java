package de.ibikus.appa.hephaestus.advisor.workshop.domain;

import java.math.BigDecimal;

/** An item of the workshop; {@code id} is the article number a customer can read, the price is in euros. */
public record Item(String id, String name, Category category, String description, BigDecimal price, int stock) {}
