package de.ibikus.appa.hephaestus.modernjava.patterns.servicelocator;

/**
 * Asks the registry for what it needs, when it needs it. Which services these are, only the body of the method tells;
 * neither the compiler nor the caller learns that one is missing.
 */
public final class LocatingOrderDesk {

    public boolean place(String product) {
        if (!Services.find(Stock.class).reserve(product)) {
            return false;
        }
        Services.find(Courier.class).book(product);
        return true;
    }
}
