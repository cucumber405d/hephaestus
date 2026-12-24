package de.ibikus.appa.hephaestus.modernjava.patterns.facade;

import de.ibikus.appa.hephaestus.modernjava.java16.Money;
import java.util.Map;

/**
 * The only public type of the package: a customer places an order with one call and never learns that a stock, a
 * cashier and a courier book exist, in which order they are asked, and what is undone when the payment fails.
 */
public final class OrderDesk {

    private final Stock stock;
    private final Cashier cashier;
    private final CourierBook couriers;

    OrderDesk(Stock stock, Cashier cashier, CourierBook couriers) {
        this.stock = stock;
        this.cashier = cashier;
        this.couriers = couriers;
    }

    public static OrderDesk open(Map<String, Integer> pieces, Money paymentLimit) {
        return new OrderDesk(new Stock(pieces), new Cashier(paymentLimit), new CourierBook());
    }

    // tag::place[]
    public boolean place(String customer, String product, Money price) {
        if (!stock.reserve(product)) {
            return false;
        }
        if (!cashier.charge(customer, price)) {
            stock.release(product);
            return false;
        }
        couriers.book(product, customer);
        return true;
    }
    // end::place[]
}
