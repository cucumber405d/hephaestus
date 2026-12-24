package de.ibikus.appa.hephaestus.advisor.assistant.domain;

import java.time.Duration;
import org.jspecify.annotations.Nullable;

/** The tokens of the conversation or of the day are used up; the model is not asked any more. */
public class BudgetExhaustedException extends RuntimeException {

    private final @Nullable Duration retryAfter;

    public BudgetExhaustedException(String message, @Nullable Duration retryAfter) {
        super(message);
        this.retryAfter = retryAfter;
    }

    /** Null when waiting does not help. */
    public @Nullable Duration retryAfter() {
        return retryAfter;
    }
}
