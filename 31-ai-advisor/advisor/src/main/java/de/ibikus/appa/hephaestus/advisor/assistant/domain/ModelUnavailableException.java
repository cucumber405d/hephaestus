package de.ibikus.appa.hephaestus.advisor.assistant.domain;

import org.jspecify.annotations.Nullable;

/** The model does not answer, or not in time. */
public class ModelUnavailableException extends RuntimeException {

    public ModelUnavailableException(String message, @Nullable Throwable cause) {
        super(message, cause);
    }
}
