package de.ibikus.appa.hephaestus.modernjava.patterns.presentation;

import de.ibikus.appa.hephaestus.modernjava.java16.Money;
import java.util.Optional;

/** The model: what an order costs and which quantity is allowed. Knows nothing about screens. */
public record OrderForm(Money price) {

    static final String HINT = "Please enter a number from 1 to 99";

    /** Empty if the text is not an allowed quantity. */
    public Optional<Money> total(String quantity) {
        return quantity.matches("[1-9][0-9]?")
                ? Optional.of(price.times(Integer.parseInt(quantity)))
                : Optional.empty();
    }
}
