package de.ibikus.appa.hephaestus.modernjava.patterns.bridge;

import java.util.function.Consumer;

/** Takes short texts only. */
public record SmsChannel(Consumer<String> transport) implements Channel {

    @Override
    public int maxLength() {
        return 40;
    }

    @Override
    public void deliver(String recipient, String text) {
        transport.accept("sms to " + recipient + ": " + text);
    }
}
