package de.ibikus.appa.hephaestus.advisor.assistant.domain;

import java.math.BigDecimal;

public record BasketLine(String itemId, String name, int quantity, BigDecimal price) {}
