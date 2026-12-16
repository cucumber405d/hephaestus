package de.ibikus.appa.hephaestus.selfcheck;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.WireMockServer;
import de.ibikus.appa.hephaestus.bdd.ScenarioContext;
import de.ibikus.appa.hephaestus.bdd.steps.http.HttpSteps;
import io.cucumber.java.AfterAll;
import io.cucumber.java.BeforeAll;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import java.net.URI;

/** Self-check only: a WireMock stub that answers like the 06 gateway, and checks that a step fails when it must. */
public class StubSteps {

    private static WireMockServer stub;
    private final ScenarioContext context;
    private final HttpSteps http;

    public StubSteps(ScenarioContext context, HttpSteps http) {
        this.context = context;
        this.http = http;
    }

    @BeforeAll
    public static void startStub() {
        stub = new WireMockServer(options().dynamicPort());
        stub.start();
        stub.stubFor(get(urlEqualTo("/api/stock/ANVIL-01"))
                .withHeader("API-Version", com.github.tomakehurst.wiremock.client.WireMock.equalTo("1"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withHeader("Deprecation", "true")
                        .withBody("{\"sku\":\"ANVIL-01\",\"available\":10}")));
        stub.stubFor(get(urlEqualTo("/api/stock/ANVIL-01"))
                .withHeader("API-Version", com.github.tomakehurst.wiremock.client.WireMock.equalTo("3"))
                .willReturn(aResponse().withStatus(400)));
        stub.stubFor(get(urlEqualTo("/slow")).willReturn(aResponse().withFixedDelay(2000)));
    }

    @AfterAll
    public static void stopStub() {
        stub.stop();
    }

    @Given("the service runs at the stub")
    public void serviceAtStub() {
        context.useBaseUrl(URI.create(stub.baseUrl()));
    }

    @Then("the step {string} fails")
    public void stepFails(String step) {
        if (!step.equals("the answer came within 1 seconds")) {
            throw new IllegalArgumentException("Unknown step for the self-check: " + step);
        }
        assertThatThrownBy(() -> http.answerCameWithin(1)).isInstanceOf(AssertionError.class);
    }
}
