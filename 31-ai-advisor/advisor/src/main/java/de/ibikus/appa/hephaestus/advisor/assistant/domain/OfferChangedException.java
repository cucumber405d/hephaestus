package de.ibikus.appa.hephaestus.advisor.assistant.domain;

import java.math.BigDecimal;

/** Between proposal and confirmation the price has changed or the pieces have gone. */
public class OfferChangedException extends RuntimeException {

    private final BigDecimal price;
    private final int stock;

    public OfferChangedException(String message, BigDecimal price, int stock) {
        super(message);
        this.price = price;
        this.stock = stock;
    }

    public BigDecimal price() {
        return price;
    }

    public int stock() {
        return stock;
    }
}
