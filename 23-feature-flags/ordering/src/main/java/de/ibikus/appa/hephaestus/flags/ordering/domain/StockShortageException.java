package de.ibikus.appa.hephaestus.flags.ordering.domain;

import java.util.List;

/** The stock precheck found SKUs short: all of them, sorted (maps to 409). */
public class StockShortageException extends OrderingException {

    private final List<String> skus;

    public StockShortageException(List<String> skus) {
        super("Not enough stock for " + String.join(", ", skus));
        this.skus = List.copyOf(skus);
    }

    public List<String> skus() {
        return skus;
    }
}
