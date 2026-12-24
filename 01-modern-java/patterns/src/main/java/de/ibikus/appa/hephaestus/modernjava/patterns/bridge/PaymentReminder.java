package de.ibikus.appa.hephaestus.modernjava.patterns.bridge;

import de.ibikus.appa.hephaestus.modernjava.java16.Money;

public record PaymentReminder(String orderId, Money amount, Channel channel) implements Notice {

    @Override
    public String text() {
        return "Order " + orderId + " is still open: please pay " + amount + ".";
    }
}
