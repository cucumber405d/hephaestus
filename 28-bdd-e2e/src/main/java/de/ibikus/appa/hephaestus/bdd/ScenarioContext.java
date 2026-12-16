package de.ibikus.appa.hephaestus.bdd;

import io.cucumber.java.After;
import io.restassured.response.Response;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

/**
 * The state of one scenario, shared by all step classes (one instance per scenario, injected by picocontainer): the
 * base URL, the last answer and how long it took, and the clean-up actions that put the environment back.
 */
public class ScenarioContext {

    private final Deque<Runnable> cleanups = new ArrayDeque<>();
    private URI baseUrl = Settings.current().baseUrl();
    private Response lastResponse;
    private Duration lastDuration = Duration.ZERO;

    public URI baseUrl() {
        return baseUrl;
    }

    public void useBaseUrl(URI url) {
        this.baseUrl = Objects.requireNonNull(url);
    }

    public Response lastResponse() {
        if (lastResponse == null) {
            throw new IllegalStateException("No request was made in this scenario yet");
        }
        return lastResponse;
    }

    public Duration lastDuration() {
        return lastDuration;
    }

    public void remember(Response response, Duration duration) {
        this.lastResponse = response;
        this.lastDuration = duration;
    }

    /** Registers an action that restores the environment; it runs after the scenario, also when the scenario fails. */
    public void onCleanup(Runnable action) {
        cleanups.push(action);
    }

    /** Runs the clean-up actions in reverse order of registration; one failing action does not stop the others. */
    @After(order = 0)
    public void cleanUp() {
        RuntimeException first = null;
        while (!cleanups.isEmpty()) {
            try {
                cleanups.pop().run();
            } catch (RuntimeException e) {
                if (first == null) {
                    first = e;
                } else {
                    first.addSuppressed(e);
                }
            }
        }
        if (first != null) {
            throw first;
        }
    }
}
