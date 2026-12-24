package de.ibikus.appa.hephaestus.advisor.assistant.application.service;

import de.ibikus.appa.hephaestus.advisor.assistant.LimitProperties;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.ModelUnavailableException;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/** One question makes up to eight calls of the model. Each has its own time limit; this is the one the customer feels. */
@Component
class Deadline {

    private final ExecutorService executor;
    private final Duration limit;

    Deadline(ExecutorService executor, LimitProperties limits) {
        this.executor = executor;
        this.limit = limits.question();
    }

    <T> T within(Supplier<T> work) {
        var running = executor.submit(work::get);
        try {
            return running.get(limit.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            running.cancel(true);
            throw new ModelUnavailableException("No answer within " + limit, e);
        } catch (InterruptedException e) {
            running.cancel(true);
            Thread.currentThread().interrupt();
            throw new ModelUnavailableException("Interrupted", e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            throw new IllegalStateException(e.getCause());
        }
    }
}
