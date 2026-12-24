package de.ibikus.appa.hephaestus.modernjava.patterns.contentrouter;

import de.ibikus.appa.hephaestus.modernjava.java16.Money;

/**
 * Test data builder: every field already has a harmless value, so a test names only what it is about. The class is
 * immutable: a prepared builder can be shared, and no test spoils it for the next one.
 */
final class OrderMessageBuilder {

    private final OrderMessage message;

    private OrderMessageBuilder(OrderMessage message) {
        this.message = message;
    }

    /** An ordinary order that no special rule applies to. */
    static OrderMessageBuilder anOrder() {
        return new OrderMessageBuilder(new OrderMessage("order-1", "anna", 1, false, Money.eur("80.00")));
    }

    OrderMessageBuilder express() {
        return new OrderMessageBuilder(
                new OrderMessage(message.orderId(), message.customer(), message.pieces(), true, message.total()));
    }

    OrderMessageBuilder withTotal(String euros) {
        return new OrderMessageBuilder(new OrderMessage(
                message.orderId(), message.customer(), message.pieces(), message.express(), Money.eur(euros)));
    }

    OrderMessage build() {
        return message;
    }
}
