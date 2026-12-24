package de.ibikus.appa.hephaestus.modernjava.patterns.bridge;

/** The implementation side: what a way of delivery can do, without knowing which notices exist. */
public interface Channel {

    int maxLength();

    void deliver(String recipient, String text);
}
