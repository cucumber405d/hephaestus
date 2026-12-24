package de.ibikus.appa.hephaestus.modernjava.patterns.composite;

import de.ibikus.appa.hephaestus.modernjava.java16.Money;

/** The leaf. */
public record Piece(String name, Money price) implements OrderPosition {

    @Override
    public int pieces() {
        return 1;
    }
}
