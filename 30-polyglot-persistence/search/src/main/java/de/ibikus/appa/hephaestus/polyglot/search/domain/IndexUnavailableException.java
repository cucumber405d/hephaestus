package de.ibikus.appa.hephaestus.polyglot.search.domain;

/** The index does not answer or is missing (maps to 503): an error, never an empty result. */
public class IndexUnavailableException extends RuntimeException {

    public IndexUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }

    public IndexUnavailableException(String message) {
        super(message);
    }
}
