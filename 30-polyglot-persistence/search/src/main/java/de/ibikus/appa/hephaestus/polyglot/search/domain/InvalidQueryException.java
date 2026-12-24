package de.ibikus.appa.hephaestus.polyglot.search.domain;

/** A query that cannot be answered (maps to 400). */
public class InvalidQueryException extends RuntimeException {

    public InvalidQueryException(String message) {
        super(message);
    }
}
