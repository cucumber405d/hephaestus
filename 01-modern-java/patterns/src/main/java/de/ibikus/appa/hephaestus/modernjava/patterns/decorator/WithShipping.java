package de.ibikus.appa.hephaestus.modernjava.patterns.decorator;

import de.ibikus.appa.hephaestus.modernjava.java16.Money;

/** Adds the shipping fee to whatever the wrapped price list answers. */
public record WithShipping(PriceList inner, Money fee) implements PriceList {

    @Override
    public Money priceOf(String product) {
        return inner.priceOf(product).plus(fee);
    }
}
