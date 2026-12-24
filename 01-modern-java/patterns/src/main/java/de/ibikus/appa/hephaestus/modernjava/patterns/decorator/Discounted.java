package de.ibikus.appa.hephaestus.modernjava.patterns.decorator;

import de.ibikus.appa.hephaestus.modernjava.java16.Money;
import java.math.BigDecimal;

/** Takes a percentage off whatever the wrapped price list answers. */
// tag::discounted[]
public record Discounted(PriceList inner, int percent) implements PriceList {

    @Override
    public Money priceOf(String product) {
        Money full = inner.priceOf(product);
        BigDecimal share = BigDecimal.valueOf(100L - percent, 2);
        return new Money(full.amount().multiply(share), full.currency());
    }
}
// end::discounted[]
