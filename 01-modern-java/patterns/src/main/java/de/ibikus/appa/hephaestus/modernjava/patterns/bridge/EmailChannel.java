package de.ibikus.appa.hephaestus.modernjava.patterns.bridge;

import java.util.function.Consumer;

/** Takes a text of any length. */
public record EmailChannel(Consumer<String> transport) implements Channel {

    @Override
    public int maxLength() {
        return Integer.MAX_VALUE;
    }

    @Override
    public void deliver(String recipient, String text) {
        transport.accept("mail to " + recipient + ": " + text);
    }
}
