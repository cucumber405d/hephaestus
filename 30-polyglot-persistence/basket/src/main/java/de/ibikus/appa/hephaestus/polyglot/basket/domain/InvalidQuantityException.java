package de.ibikus.appa.hephaestus.polyglot.basket.domain;

/** A change that no basket allows (maps to 400). */
public class InvalidQuantityException extends RuntimeException {

    public InvalidQuantityException(String message) {
        super(message);
    }
}
