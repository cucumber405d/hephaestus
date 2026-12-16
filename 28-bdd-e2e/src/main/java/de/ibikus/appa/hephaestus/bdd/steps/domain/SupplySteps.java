package de.ibikus.appa.hephaestus.bdd.steps.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.bdd.ScenarioContext;
import de.ibikus.appa.hephaestus.bdd.steps.http.HttpSteps;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import java.time.Duration;

/**
 * 08: Inventory asks the supplier for an offer through one of three resilience mechanisms (r4j = Resilience4j, sccb =
 * Spring Cloud Circuit Breaker, spring = Spring 7 retry); the network to the supplier is broken with Toxiproxy, the
 * supplier itself through its admin faults. Faults and toxics are removed after every scenario.
 */
public class SupplySteps {

    private static final String SUPPLIER = System.getProperty("bdd.url.supplier", "http://localhost:8090");
    private static final String TOXIPROXY = System.getProperty("bdd.url.toxiproxy", "http://localhost:8474");

    private final ScenarioContext context;
    private final HttpSteps http;
    private int callsBefore;

    public SupplySteps(ScenarioContext context, HttpSteps http) {
        this.context = context;
        this.http = http;
    }

    @When("I ask {word} for the offer {string}")
    public void ask(String mechanism, String sku) {
        http.call(http.request(), "GET", "/api/supply/" + mechanism + "/" + sku);
    }

    @Then("the answer is {int} with source {string}")
    public void answerFrom(int status, String source) {
        Response response = context.lastResponse();
        assertThat(response.statusCode() + " " + response.jsonPath().getString("source"))
                .as("status and source; body %s", response.asString())
                .isEqualTo(status + " " + source);
    }

    @When("I ask {word} for the offer {string} {int} times, each answered from the cache")
    public void askManyTimes(String mechanism, String sku, int times) {
        callsBefore = supplierCalls();
        for (int i = 1; i <= times; i++) {
            ask(mechanism, sku);
            Response response = context.lastResponse();
            assertThat(response.statusCode() + " " + response.jsonPath().getString("source"))
                    .as("%s, request %d of %d", mechanism, i, times)
                    .isEqualTo("200 cache");
        }
    }

    @Then("at most {int} calls reached the supplier")
    public void atMostCalls(int calls) {
        assertThat(supplierCalls() - callsBefore)
                .as("calls that reached the supplier")
                .isLessThanOrEqualTo(calls);
    }

    @Then("exactly {int} calls reached the supplier")
    public void exactlyCalls(int calls) {
        assertThat(supplierCalls() - callsBefore)
                .as("calls that reached the supplier")
                .isEqualTo(calls);
    }

    @Given("the network to the supplier adds {int} ms of latency")
    public void latency(int millis) {
        toxic(
                "latency",
                "{\"name\":\"latency\",\"type\":\"latency\",\"stream\":\"downstream\",\"attributes\":" + "{\"latency\":"
                        + millis + "}}");
    }

    @Given("the network to the supplier resets every connection")
    public void reset() {
        toxic("reset", "{\"name\":\"reset\",\"type\":\"reset_peer\",\"attributes\":{\"timeout\":0}}");
    }

    @Given("the supplier answers 503 to everything")
    public void supplierDown() {
        context.onCleanup(SupplySteps::healSupplier);
        RestAssured.given()
                .contentType(ContentType.JSON)
                .body("{\"errorRate\":1.0,\"status\":503,\"delayMs\":0}")
                .put(SUPPLIER + "/admin/faults")
                .then()
                .statusCode(org.hamcrest.Matchers.lessThan(300));
    }

    @Given("the supplier is healthy again")
    public void supplierHealthy() {
        healSupplier();
    }

    @When("the breakers' open interval of {int} seconds has passed")
    public void openIntervalPassed(int seconds) throws InterruptedException {
        Thread.sleep(Duration.ofSeconds(seconds));
    }

    private void toxic(String name, String json) {
        context.onCleanup(() -> RestAssured.delete(TOXIPROXY + "/proxies/supplier/toxics/" + name));
        RestAssured.given()
                .contentType(ContentType.JSON)
                .body(json)
                .post(TOXIPROXY + "/proxies/supplier/toxics")
                .then()
                .statusCode(org.hamcrest.Matchers.lessThan(300));
    }

    private static void healSupplier() {
        RestAssured.delete(SUPPLIER + "/admin/faults");
    }

    private static int supplierCalls() {
        return RestAssured.get(SUPPLIER + "/admin/stats").jsonPath().getInt("offerCalls");
    }
}
