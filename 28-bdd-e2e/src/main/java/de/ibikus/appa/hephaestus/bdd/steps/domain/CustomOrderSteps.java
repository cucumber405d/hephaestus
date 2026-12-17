package de.ibikus.appa.hephaestus.bdd.steps.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.bdd.ScenarioContext;
import de.ibikus.appa.hephaestus.bdd.steps.http.HttpSteps;
import de.ibikus.appa.hephaestus.bdd.steps.wait.Waits;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * 14, 15, 16: a custom order is quoted by Forge over gRPC and becomes a work order in forge-service (Avro through
 * Apicurio); the smith completes it and the order becomes READY. Stock orders need no quote.
 */
public class CustomOrderSteps {

    static final String FORGE = System.getProperty("bdd.url.forge", "http://localhost:18081");
    private static final String REGISTRY = System.getProperty("bdd.url.registry", "http://localhost:18085");

    private final ScenarioContext context;
    private final HttpSteps http;
    private final java.util.List<String> customOrders = new java.util.ArrayList<>();
    private String orderId;
    private String workOrderId;

    public CustomOrderSteps(ScenarioContext context, HttpSteps http) {
        this.context = context;
        this.http = http;
    }

    @When("a custom order for {int} {string} is placed")
    public void customOrder(int quantity, String material) {
        place("{\"customerId\":\"e2e\",\"custom\":true,\"material\":\"%s\",\"quantity\":%d}"
                .formatted(material, quantity));
        customOrders.add(orderId);
    }

    /** The custom orders placed in this scenario, in order. */
    public java.util.List<String> customOrders() {
        return java.util.List.copyOf(customOrders);
    }

    @When("a stock order for {string} is placed")
    public void stockOrder(String sku) {
        place("{\"customerId\":\"e2e\",\"sku\":\"%s\"}".formatted(sku));
    }

    @Then("the order status is {word}")
    public void statusIs(String status) {
        assertThat(order().getString("status"))
                .as("order %s: %s", orderId, order().prettify())
                .isEqualTo(status);
    }

    @Then("the order becomes {word} within {int} seconds")
    public void becomes(String status, int seconds) {
        Waits.until(
                "order " + orderId + " becomes " + status,
                Duration.ofSeconds(seconds),
                () -> order().getString("status") + " (" + order().getString("reason") + ")",
                seen -> seen.startsWith(status + " "));
    }

    @Then("its price is {int} cents and its lead time {int} days")
    public void quote(int cents, int days) {
        JsonPath order = order();
        assertThat(order.getInt("priceCents")).as("price of %s", orderId).isEqualTo(cents);
        assertThat(order.getInt("leadTimeDays")).as("lead time of %s", orderId).isEqualTo(days);
    }

    @Then("the rejection reason is {string}")
    public void reason(String reason) {
        assertThat(order().getString("reason")).as("reason of %s", orderId).isEqualTo(reason);
    }

    @When("the smith starts and completes the order's work order")
    public void smithCompletes() {
        workOrderId = workOrderOf(orderId);
        assertThat(RestAssured.post(FORGE + "/api/work-orders/" + workOrderId + "/start")
                        .statusCode())
                .as("start %s", workOrderId)
                .isEqualTo(200);
        assertThat(RestAssured.post(FORGE + "/api/work-orders/" + workOrderId + "/complete")
                        .statusCode())
                .as("complete %s", workOrderId)
                .isEqualTo(200);
    }

    @Then("the schema {string} has the compatibility rule {string}")
    public void compatibility(String artifact, String rule) {
        String body = RestAssured.get(
                        REGISTRY + "/apis/registry/v3/groups/default/artifacts/" + artifact + "/rules/COMPATIBILITY")
                .then()
                .statusCode(200)
                .extract()
                .asString();
        assertThat(body).as("compatibility rule of %s", artifact).contains(rule);
    }

    /** The order placed last in this scenario. */
    public String orderId() {
        assertThat(orderId).as("an order was placed in this scenario").isNotNull();
        return orderId;
    }

    /** The work order of an order in forge-service, waiting until the Avro request has arrived. */
    public String workOrderOf(String order) {
        return Waits.until(
                "a work order in forge-service for " + order + " (Avro request lost?)",
                Duration.ofSeconds(30),
                () -> {
                    List<Map<String, Object>> all = RestAssured.get(FORGE + "/api/work-orders")
                            .jsonPath()
                            .getList("$");
                    return all.stream()
                            .filter(w -> order.equals(w.get("orderId")))
                            .map(w -> (String) w.get("id"))
                            .findFirst()
                            .orElse("");
                },
                id -> !id.isEmpty());
    }

    private void place(String body) {
        http.call(http.request().contentType(ContentType.JSON).body(body), "POST", "/api/orders");
        assertThat(context.lastResponse().statusCode())
                .as("place order: %s", context.lastResponse().asString())
                .isBetween(200, 299);
        orderId = context.lastResponse().jsonPath().getString("id");
    }

    private JsonPath order() {
        return RestAssured.given()
                .baseUri(context.baseUrl().toString())
                .get("/api/orders/" + orderId())
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
    }
}
