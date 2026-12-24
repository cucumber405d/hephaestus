package de.ibikus.appa.hephaestus.modernjava.patterns.facade;

import de.ibikus.appa.hephaestus.modernjava.java16.Money;
import java.util.ArrayList;
import java.util.List;

/** Declines everything above the limit, like the fake payment provider of the services. */
final class Cashier {

    private final Money limit;
    private final List<String> charged = new ArrayList<>();

    Cashier(Money limit) {
        this.limit = limit;
    }

    boolean charge(String customer, Money price) {
        if (price.amount().compareTo(limit.amount()) > 0) {
            return false;
        }
        charged.add(customer + ": " + price);
        return true;
    }

    List<String> charged() {
        return List.copyOf(charged);
    }
}
