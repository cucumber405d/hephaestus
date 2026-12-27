package de.ibikus.appa.hephaestus.modernjava.patterns.servicelocator;

import static java.util.Objects.requireNonNull;

/** The same desk with constructor injection: the list of what it needs is the constructor. */
public final class InjectedOrderDesk {

    private final Stock stock;
    private final Courier courier;

    public InjectedOrderDesk(Stock stock, Courier courier) {
        this.stock = requireNonNull(stock);
        this.courier = requireNonNull(courier);
    }

    public boolean place(String product) {
        if (!stock.reserve(product)) {
            return false;
        }
        courier.book(product);
        return true;
    }
}
