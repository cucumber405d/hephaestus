package de.ibikus.appa.hephaestus.modernjava.patterns.leaderelection;

import java.util.ArrayList;
import java.util.List;

/**
 * What the leader works on. It checks the token itself (fencing): the lease was valid when the leader looked, not
 * necessarily when the order arrives.
 */
public final class SupplierOrders {

    private final List<String> orders = new ArrayList<>();
    private long newest;

    public synchronized void place(long token, String order) {
        if (token < newest) {
            throw new IllegalStateException("Token " + token + " is of a former leader, the current one has " + newest);
        }
        newest = token;
        orders.add(order);
    }

    public synchronized List<String> placed() {
        return List.copyOf(orders);
    }
}
