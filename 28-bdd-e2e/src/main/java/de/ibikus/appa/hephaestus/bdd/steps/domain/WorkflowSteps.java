package de.ibikus.appa.hephaestus.bdd.steps.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.bdd.ScenarioContext;
import de.ibikus.appa.hephaestus.bdd.steps.http.HttpSteps;
import de.ibikus.appa.hephaestus.bdd.steps.wait.Waits;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.specification.RequestSpecification;
import java.time.Duration;
import java.util.List;

/**
 * 17: the saga of 10 as a Temporal workflow. An order is followed through its status, its reason and its history of
 * steps; the participants' admin views show the reservation and the delivery; the workflow's live view is a query.
 * Faults are removed after the scenario.
 */
public class WorkflowSteps {

    private static final String PAYMENT = System.getProperty("bdd.url.payment17", "http://localhost:18081");
    private static final String INVENTORY = System.getProperty("bdd.url.inventory17", "http://localhost:18082");
    private static final String DELIVERY = System.getProperty("bdd.url.delivery17", "http://localhost:18083");

    private final ScenarioContext context;
    private final HttpSteps http;
    private String orderId;
    private int digestsBefore;

    public WorkflowSteps(ScenarioContext context, HttpSteps http) {
        this.context = context;
        this.http = http;
    }

    @When("{word} places an order of {int} {string}")
    public void place(String customer, int quantity, String sku) {
        orderId = placeWith(http.request(), customer, quantity, sku);
    }

    @When("{word} places an order of {int} {string} twice with the same Idempotency-Key")
    public void placeTwice(String customer, int quantity, String sku) {
        String key = "e2e-" + System.nanoTime();
        String first = placeWith(http.request().header("Idempotency-Key", key), customer, quantity, sku);
        String second = placeWith(http.request().header("Idempotency-Key", key), customer, quantity, sku);
        assertThat(second).as("the second order with key %s", key).isEqualTo(first);
        orderId = first;
    }

    @Then("the order's status becomes {word} within {int} seconds")
    public void statusBecomes(String status, int seconds) {
        Waits.until(
                "order " + orderId + " becomes " + status,
                Duration.ofSeconds(seconds),
                () -> describe(order()),
                seen -> seen.startsWith(status + " "));
    }

    @Then("the order's status is {word}")
    public void statusIs(String status) {
        assertThat(order().getString("status"))
                .as("order %s: %s", orderId, describe(order()))
                .isEqualTo(status);
    }

    @Then("the order's reason is {string}")
    public void reason(String reason) {
        assertThat(order().getString("reason")).as("reason of %s", orderId).isEqualTo(reason);
    }

    @Then("the order's history contains {string} within {int} seconds")
    public void historyContains(String entry, int seconds) {
        Waits.until(
                "order " + orderId + " has '" + entry + "'",
                Duration.ofSeconds(seconds),
                () -> history(),
                entries -> entries.contains(entry));
    }

    @Then("the order's history has {string}")
    public void historyHas(String entry) {
        assertThat(history()).as("history of %s", orderId).contains(entry);
    }

    @Then("the order's history has no {string}")
    public void historyHasNo(String entry) {
        assertThat(history()).as("history of %s", orderId).doesNotContain(entry);
    }

    @Then("Payment holds the order's reservation as {word}")
    public void paymentStatus(String status) {
        Waits.until(
                "Payment's reservation of " + orderId + " is " + status,
                Duration.ofSeconds(20),
                () -> RestAssured.get(PAYMENT + "/admin/reservations/" + orderId)
                        .jsonPath()
                        .getString("status"),
                status::equals);
    }

    @Then("Delivery holds the order's delivery as {word}")
    public void deliveryStatus(String status) {
        assertThat(RestAssured.get(DELIVERY + "/admin/deliveries/" + orderId)
                        .jsonPath()
                        .getString("status"))
                .as("Delivery's delivery of %s", orderId)
                .isEqualTo(status);
    }

    @Then("the workflow's live view shows {word} at step {word}")
    public void liveAtStep(String status, String step) {
        JsonPath live = live();
        assertThat(live.getString("status") + " " + live.getString("step"))
                .as("live view (a query to the workflow)")
                .isEqualTo(status + " " + step);
    }

    @Then("the workflow's live view shows {word}")
    public void live(String status) {
        assertThat(live().getString("status"))
                .as("live view of the closed workflow")
                .isEqualTo(status);
    }

    @Given("there is no courier for {word}")
    public void noCourier(String customer) {
        faults(DELIVERY, "{\"failCustomers\":[\"%s\"],\"transientFailures\":0,\"delayMs\":0}".formatted(customer));
    }

    @Given("Payment answers after {int} ms")
    public void slowPayment(int millis) {
        faults(PAYMENT, "{\"failCustomers\":[],\"transientFailures\":0,\"delayMs\":%d}".formatted(millis));
    }

    @When("the order is cancelled with the reason {string}")
    public void cancel(String reason) {
        http.call(
                http.request().contentType(ContentType.JSON).body("{\"reason\":\"%s\"}".formatted(reason)),
                "POST",
                "/api/orders/" + orderId + "/cancel");
        http.answerIs(202);
    }

    @When("the faults are removed")
    public void heal() {
        healAll();
    }

    @When("the customer confirms the receipt")
    public void receipt() {
        http.call(http.request(), "POST", "/api/orders/" + orderId + "/receipt");
        http.answerIs(202);
    }

    @When("the digest schedule is triggered")
    public void triggerDigest() {
        digestsBefore = digests();
        http.call(http.request(), "POST", "/admin/digests/trigger");
        http.answerIs(202);
    }

    @Then("a new digest is written within {int} seconds")
    public void newDigest(int seconds) {
        Waits.until(
                "a new digest row (before: " + digestsBefore + ")",
                Duration.ofSeconds(seconds),
                this::digests,
                n -> n > digestsBefore);
    }

    private String placeWith(RequestSpecification spec, String customer, int quantity, String sku) {
        http.call(
                spec.contentType(ContentType.JSON)
                        .body("{\"customerId\":\"%s\",\"lines\":[{\"sku\":\"%s\",\"quantity\":%d}]}"
                                .formatted(customer, sku, quantity)),
                "POST",
                "/api/orders");
        assertThat(context.lastResponse().statusCode())
                .as("place order: %s", context.lastResponse().asString())
                .isBetween(200, 299);
        return context.lastResponse().jsonPath().getString("id");
    }

    private JsonPath order() {
        assertThat(orderId).as("an order was placed in this scenario").isNotNull();
        return get("/api/orders/" + orderId);
    }

    private JsonPath live() {
        return get("/api/orders/" + orderId + "/live");
    }

    private List<String> history() {
        return order().getList("history.entry", String.class);
    }

    private int digests() {
        return get("/admin/digests").getList("$").size();
    }

    private JsonPath get(String path) {
        return RestAssured.given()
                .baseUri(context.baseUrl().toString())
                .get(path)
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
    }

    private void faults(String url, String json) {
        context.onCleanup(WorkflowSteps::healAll);
        RestAssured.given()
                .contentType(ContentType.JSON)
                .body(json)
                .put(url + "/admin/faults")
                .then()
                .statusCode(200);
    }

    private static void healAll() {
        for (String url : List.of(PAYMENT, INVENTORY, DELIVERY)) {
            RestAssured.delete(url + "/admin/faults");
        }
    }

    private static String describe(JsonPath order) {
        return order.getString("status") + " (" + order.getString("reason") + ") " + order.getList("history.entry");
    }
}
