package de.ibikus.appa.hephaestus.bdd.steps.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.bdd.ScenarioContext;
import de.ibikus.appa.hephaestus.bdd.steps.http.HttpSteps;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.http.ContentType;
import io.restassured.response.Response;

/**
 * 18 (the catalog of 02 in every start variant): categories and items with an Idempotency-Key, conditional requests
 * with ETags, JSON Merge Patch, search, problem details, and the contract as a static resource.
 */
public class CatalogSteps {

    private final ScenarioContext context;
    private final HttpSteps http;
    private String category;
    private String item;
    private String etag;
    private String key;
    private String itemBody;

    public CatalogSteps(ScenarioContext context, HttpSteps http) {
        this.context = context;
        this.http = http;
    }

    @When("a category {string} is created")
    public void category(String name) {
        Response r = http.call(
                http.request()
                        .contentType(ContentType.JSON)
                        .body("{\"name\":\"%s-%d\"}".formatted(name, System.nanoTime())),
                "POST",
                "/api/categories");
        http.answerIs(201);
        category = r.jsonPath().getString("id");
    }

    @When("an item {string} for {string} EUR is created in it with an Idempotency-Key")
    public void item(String name, String amount) {
        key = "e2e-" + System.nanoTime();
        itemBody = "{\"name\":\"%s\",\"price\":{\"amount\":\"%s\",\"currency\":\"EUR\"},\"categoryId\":\"%s\"}"
                .formatted(name, amount, category);
        Response r = http.call(
                http.request()
                        .contentType(ContentType.JSON)
                        .header("Idempotency-Key", key)
                        .body(itemBody),
                "POST",
                "/api/items");
        http.answerIs(201);
        item = r.jsonPath().getString("id");
    }

    @Then("the same request again returns the same item")
    public void replay() {
        Response r = http.call(
                http.request()
                        .contentType(ContentType.JSON)
                        .header("Idempotency-Key", key)
                        .body(itemBody),
                "POST",
                "/api/items");
        assertThat(r.statusCode()).as("idempotent replay").isIn(200, 201);
        assertThat(r.jsonPath().getString("id"))
                .as("idempotent replay: the same item")
                .isEqualTo(item);
    }

    @When("the item is read")
    public void read() {
        Response r = http.call(http.request(), "GET", "/api/items/" + item);
        http.answerIs(200);
        etag = r.header("ETag");
        assertThat(etag).as("ETag of the item").isNotBlank();
    }

    @Then("reading it again with its ETag answers 304")
    public void notModified() {
        http.call(http.request().header("If-None-Match", etag), "GET", "/api/items/" + item);
        http.answerIs(304);
    }

    @When("the item is renamed to {string} with a merge patch and its ETag")
    public void patch(String name) {
        http.call(
                http.request()
                        .contentType("application/merge-patch+json")
                        .header("If-Match", etag)
                        .body("{\"name\":\"%s\",\"description\":\"heavy\"}".formatted(name)),
                "PATCH",
                "/api/items/" + item);
        http.answerIs(200);
        http.answerFieldIs("name", name);
    }

    @Then("a search in its category for {string} from a price of {int} finds it")
    public void search(String q, int minPrice) {
        http.call(http.request(), "GET", "/api/items?category=" + category + "&q=" + q + "&minPrice=" + minPrice);
        http.answerIs(200);
        assertThat(context.lastResponse().jsonPath().getString("content[0].id"))
                .as("first search hit")
                .isEqualTo(item);
    }

    @Then("the answer is a problem detail")
    public void problemDetail() {
        assertThat(context.lastResponse().contentType()).as("Content-Type").contains("application/problem+json");
    }
}
