package de.ibikus.appa.hephaestus.wf.ordering.domain;

/** One order line: article and quantity (at least one). */
public record OrderLine(String sku, int quantity) {

    public OrderLine {
        if (quantity < 1) {
            throw new IllegalArgumentException("quantity of " + sku + " must be at least 1");
        }
    }
}
