package de.ibikus.appa.hephaestus.wf.ordering.application;

/** Temporal did not answer: nothing was changed, the client may try again (503). */
public class FlowsUnavailableException extends RuntimeException {

    public FlowsUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
