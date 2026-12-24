package de.ibikus.appa.hephaestus.advisor.workshop.domain;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * One confirmed wish of a customer. {@code changeId} makes it safe to send twice; {@code expectedPrice} is the price the
 * customer has agreed to.
 */
public record BasketChange(UUID changeId, UUID basketId, String itemId, int quantity, BigDecimal expectedPrice) {

    public static final int MAX_QUANTITY = 99;

    public BasketChange {
        if (quantity < 1 || quantity > MAX_QUANTITY) {
            throw new InvalidRequestException("quantity must be between 1 and " + MAX_QUANTITY);
        }
    }
}
