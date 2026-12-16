package de.ibikus.appa.hephaestus.bdd.steps.wait;

import de.ibikus.appa.hephaestus.bdd.steps.http.HttpSteps;
import io.cucumber.java.en.Then;
import java.time.Duration;

/** Technique: waiting for an endpoint. */
public class WaitSteps {

    private final HttpSteps http;

    public WaitSteps(HttpSteps http) {
        this.http = http;
    }

    @Then("within {int} seconds GET {string} answers {int}")
    public void withinSecondsGetAnswers(int seconds, String path, int status) {
        Waits.until(
                "GET " + path + " answers " + status,
                Duration.ofSeconds(seconds),
                () -> http.call(http.request(), "GET", path).statusCode(),
                code -> code == status);
    }
}
