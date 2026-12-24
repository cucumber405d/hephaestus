package de.ibikus.appa.hephaestus.advisor.assistant.domain;

/** The workshop with its items and baskets does not answer. */
public class WorkshopUnavailableException extends RuntimeException {

    public WorkshopUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
