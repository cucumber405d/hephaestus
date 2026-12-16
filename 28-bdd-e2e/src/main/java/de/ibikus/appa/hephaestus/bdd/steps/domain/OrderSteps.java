package de.ibikus.appa.hephaestus.bdd.steps.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.bdd.ScenarioContext;
import de.ibikus.appa.hephaestus.bdd.steps.compose.ComposeSteps;
import de.ibikus.appa.hephaestus.bdd.steps.http.HttpSteps;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import java.net.URI;

/**
 * The workshop's orders and stock as a client of the gateway sees them (06 and the subprojects built on it): place an
 * order, read it back, read the availability of an article.
 */
public class OrderSteps {

    private final ScenarioContext context;
    private final HttpSteps http;
    private final ComposeSteps compose;
    private String orderPath;

    public OrderSteps(ScenarioContext context, HttpSteps http, ComposeSteps compose) {
        this.context = context;
        this.http = http;
        this.compose = compose;
    }

    @When("I place an order for {int} {string}")
    public void placeOrder(int quantity, String sku) {
        String body = "{\"lines\":[{\"sku\":\"%s\",\"quantity\":%d}]}".formatted(sku, quantity);
        Response response =
                http.call(http.request().contentType(ContentType.JSON).body(body), "POST", "/api/orders");
        String location = response.header("Location");
        // the Location may be absolute (the service's own host); the client follows its path through the gateway
        orderPath = location == null ? null : URI.create(location).getPath();
    }

    @Then("the order is confirmed")
    public void orderConfirmed() {
        http.answerIs(201);
        assertThat(orderPath).as("Location of the new order").isNotBlank();
        http.call(http.request(), "GET", orderPath);
        http.answerIs(200);
        http.answerFieldIs("status", "CONFIRMED");
    }

    @Then("the order is refused with {int}")
    public void orderRefused(int status) {
        http.answerIs(status);
    }

    @Then("the order is refused with {int} naming {string}")
    public void orderRefusedNaming(int status, String sku) {
        http.answerIs(status);
        assertThat(context.lastResponse().asString())
                .as("the refusal names the article")
                .contains("\"sku\":\"" + sku + "\"");
    }

    @Then("the availability of {string} is {int}")
    public void availabilityIs(String sku, int available) {
        http.call(http.request(), "GET", "/api/orders/availability/" + sku);
        http.answerIs(200);
        http.answerFieldIs("available", Integer.toString(available));
    }

    @Then("the availability of {string} is answered")
    public void availabilityAnswered(String sku) {
        http.call(http.request(), "GET", "/api/orders/availability/" + sku);
        http.answerIs(200);
    }

    @Given("the inventory service is stopped")
    public void inventoryStopped() {
        compose.serviceStopped("inventory");
    }
}
