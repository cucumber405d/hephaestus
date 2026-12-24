package de.ibikus.appa.hephaestus.modernjava.patterns.decorator;

import de.ibikus.appa.hephaestus.modernjava.java16.Money;

/** Answers what a product costs. One method, so a lambda can be a price list or a wrapper around one. */
@FunctionalInterface
public interface PriceList {

    Money priceOf(String product);
}
