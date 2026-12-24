package de.ibikus.appa.hephaestus.modernjava.patterns.bridge;

public record OrderReady(String orderId, Channel channel) implements Notice {

    @Override
    public String text() {
        return "Your order " + orderId + " is ready. You can collect it at the workshop until 18:00.";
    }
}
