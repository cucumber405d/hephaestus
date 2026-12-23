package de.ibikus.appa.hephaestus.polyglot.basket.domain;

import java.util.Objects;
import java.util.UUID;

/**
 * More or fewer pieces of one item. A change instead of a new quantity: two tabs adding one piece each make two. The
 * basket does not know the catalog, so it neither checks the item nor holds a price that may have changed.
 */
public record QuantityChange(UUID itemId, int delta) {

    /** The most pieces of one item in a basket, and the largest change. */
    public static final int MAX_QUANTITY = 999;

    public QuantityChange {
        Objects.requireNonNull(itemId, "itemId");
        if (delta == 0 || delta < -MAX_QUANTITY || delta > MAX_QUANTITY) {
            throw new InvalidQuantityException(
                    "delta must be between -" + MAX_QUANTITY + " and " + MAX_QUANTITY + ", but not 0");
        }
    }
}
