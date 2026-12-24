package de.ibikus.appa.hephaestus.modernjava.patterns.composite;

import de.ibikus.appa.hephaestus.modernjava.java16.Money;

/** One line of an order: a single piece or a kit. The caller asks both the same questions. */
public sealed interface OrderPosition permits Piece, Kit {

    String name();

    Money price();

    int pieces();
}
