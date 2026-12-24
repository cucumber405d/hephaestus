package de.ibikus.appa.hephaestus.modernjava.patterns.iterator;

import java.util.List;

/** One page of order numbers; a page may be empty without being the last one. */
public record Page(List<String> orders, boolean last) {

    public Page {
        orders = List.copyOf(orders);
    }
}
