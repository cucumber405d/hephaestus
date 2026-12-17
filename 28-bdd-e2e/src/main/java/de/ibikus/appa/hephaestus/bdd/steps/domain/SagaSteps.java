package de.ibikus.appa.hephaestus.bdd.steps.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.bdd.ScenarioContext;
import de.ibikus.appa.hephaestus.bdd.steps.compose.ComposeSteps;
import de.ibikus.appa.hephaestus.bdd.steps.http.HttpSteps;
import de.ibikus.appa.hephaestus.bdd.steps.wait.Waits;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The order saga of 10 in both styles (choreography, orchestration): orders are remembered per style, so one scenario
 * can follow one order of each. The participants are called directly for their admin endpoints (faults, stats).
 */
public class SagaSteps {

    private static final String PAYMENT = url("payment", "http://localhost:8081");
    private static final String DELIVERY = url("delivery", "http://localhost:8083");
    private static final String INVENTORY = url("inventory", "http://localhost:8082");

    private final ScenarioContext context;
    private final HttpSteps http;
    private final ComposeSteps compose;
    private final Map<String, String> orders = new HashMap<>();
    private int duplicatesBefore;

    public SagaSteps(ScenarioContext context, HttpSteps http, ComposeSteps compose) {
        this.context = context;
        this.http = http;
        this.compose = compose;
    }

    @When("{word} orders {int} {string} with the {word} saga")
    public void order(String customer, int quantity, String sku, String style) {
        String body = "{\"customerId\":\"%s\",\"saga\":\"%s\",\"lines\":[{\"sku\":\"%s\",\"quantity\":%d}]}"
                .formatted(customer, style, sku, quantity);
        Response response =
                http.call(http.request().contentType(ContentType.JSON).body(body), "POST", "/api/orders");
        http.answerIs(202);
        orders.put(style, response.jsonPath().getString("id"));
    }

    @Then("the {word} order becomes {word} within {int} seconds")
    public void orderBecomes(String style, String status, int seconds) {
        Waits.until(
                style + " order " + id(style) + " becomes " + status,
                Duration.ofSeconds(seconds),
                () -> describe(order(style)),
                seen -> seen.startsWith(status + " "));
    }

    @Then("the {word} order is still {word}")
    public void orderIsStill(String style, String status) {
        assertThat(order(style).getString("status"))
                .as("%s order %s", style, describe(order(style)))
                .isEqualTo(status);
    }

    @Then("the {word} order's rejection reason is {string}")
    public void rejectionReason(String style, String reason) {
        assertThat(order(style).getString("reason"))
                .as("reason of the %s order", style)
                .isEqualTo(reason);
    }

    @Then("the {word} order's history contains {string} within {int} seconds")
    public void historyContains(String style, String entry, int seconds) {
        Waits.until(
                style + " order history contains " + entry,
                Duration.ofSeconds(seconds),
                () -> describe(order(style)),
                seen -> seen.contains(entry));
    }

    @Given("delivery fails for {word}")
    public void deliveryFailsFor(String customer) {
        context.onCleanup(SagaSteps::healAll);
        RestAssured.given()
                .contentType(ContentType.JSON)
                .body("{\"failCustomers\":[\"%s\"],\"delayMs\":0}".formatted(customer))
                .put(DELIVERY + "/admin/faults")
                .then()
                .statusCode(lessThan300());
    }

    @When("the first message of the {word} order is republished")
    public void republish(String style) {
        duplicatesBefore = duplicates();
        http.call(http.request(), "POST", "/admin/republish/" + id(style));
        http.answerIs(202);
    }

    @Then("Payment recognises a duplicate within {int} seconds")
    public void paymentRecognisesDuplicate(int seconds) {
        Waits.until(
                "Payment counts a duplicate (before: " + duplicatesBefore + ")",
                Duration.ofSeconds(seconds),
                SagaSteps::duplicates,
                now -> now > duplicatesBefore);
    }

    @Then("the outbox holds at least {int} unsent publications")
    public void outboxHolds(int atLeast) {
        String out = compose.exec(
                "postgres",
                "psql",
                "-U",
                "postgres",
                "-d",
                "ordering",
                "-tAc",
                "select count(*) from event_publication where completion_date is null");
        assertThat(Integer.parseInt(out.strip()))
                .as("unsent outbox publications")
                .isGreaterThanOrEqualTo(atLeast);
    }

    @When("the delivery service is back")
    public void deliveryBack() {
        compose.serviceStarted("delivery");
        Waits.until(
                "delivery ready",
                Duration.ofSeconds(180),
                () -> RestAssured.get(DELIVERY + "/actuator/health/readiness").statusCode(),
                code -> code == 200);
    }

    /** The id of the order placed with this saga style in this scenario. */
    public String id(String style) {
        String id = orders.get(style);
        assertThat(id)
                .as("an order with the %s saga was placed in this scenario", style)
                .isNotNull();
        return id;
    }

    private JsonPath order(String style) {
        return RestAssured.given()
                .baseUri(context.baseUrl().toString())
                .get("/api/orders/" + id(style))
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
    }

    /** "STATUS reason [history entries]" — what a failure message should show. */
    private static String describe(JsonPath order) {
        List<String> history = order.getList("history.entry", String.class);
        return order.getString("status") + " " + order.getString("reason") + " " + history;
    }

    private static int duplicates() {
        return RestAssured.get(PAYMENT + "/admin/stats").jsonPath().getInt("duplicates");
    }

    private static void healAll() {
        for (String service : List.of(PAYMENT, INVENTORY, DELIVERY)) {
            RestAssured.delete(service + "/admin/faults");
        }
    }

    private static org.hamcrest.Matcher<Integer> lessThan300() {
        return org.hamcrest.Matchers.lessThan(300);
    }

    private static String url(String service, String fallback) {
        return System.getProperty("bdd.url." + service, fallback);
    }
}
