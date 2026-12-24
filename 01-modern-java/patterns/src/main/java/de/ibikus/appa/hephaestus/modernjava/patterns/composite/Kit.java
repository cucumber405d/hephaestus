package de.ibikus.appa.hephaestus.modernjava.patterns.composite;

import de.ibikus.appa.hephaestus.modernjava.java16.Money;
import java.util.List;

/**
 * The node: its parts are pieces or other kits. The parts are copied and must exist before the kit, so a kit can
 * never contain itself; a mutable composite has to check that.
 */
// tag::kit[]
public record Kit(String name, List<OrderPosition> parts) implements OrderPosition {

    public Kit {
        parts = List.copyOf(parts);
    }

    @Override
    public Money price() {
        return parts.stream().map(OrderPosition::price).reduce(Money.eur("0"), Money::plus);
    }

    @Override
    public int pieces() {
        return parts.stream().mapToInt(OrderPosition::pieces).sum();
    }
}
// end::kit[]
