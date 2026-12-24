package de.ibikus.appa.hephaestus.bdd.steps.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.bdd.ScenarioContext;
import de.ibikus.appa.hephaestus.bdd.steps.http.HttpSteps;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import java.math.BigDecimal;
import java.net.URI;
import java.util.Map;
import java.util.UUID;

/** 31, the assistant of the workshop. The stack runs with the stub in place of the model; the ports are those of compose. */
public class AdvisorSteps {

    private static final URI ADVISOR = URI.create("http://localhost:18310");
    private static final String BASKETS = "http://localhost:18311/api/baskets/";

    private final ScenarioContext context;
    private final HttpSteps http;
    /** One scenario is one conversation, and the conversation is the basket. */
    private final String customer = UUID.randomUUID().toString();

    private JsonPath reply;

    public AdvisorSteps(ScenarioContext context, HttpSteps http) {
        this.context = context;
        this.http = http;
    }

    @When("a customer asks {string}")
    public void asks(String question) {
        context.useBaseUrl(ADVISOR);
        var body = Map.of("conversationId", customer, "message", question);
        http.call(http.request().contentType(ContentType.JSON).body(body), "POST", "/api/chat");
        reply = context.lastResponse().jsonPath();
    }

    @Then("the assistant answers with the source {string}")
    public void answersWithSource(String source) {
        assertThat(reply.getBoolean("refused")).as("refused").isFalse();
        assertThat(reply.getList("sources.id", String.class)).contains(source);
    }

    @Then("the assistant refuses")
    public void refuses() {
        http.answerIs(200);
        assertThat(reply.getBoolean("refused")).as("refused").isTrue();
        assertThat(reply.getList("sources")).isEmpty();
        assertThat(reply.getList("items")).isEmpty();
    }

    @Then("the answer contains {string}")
    public void answerContains(String text) {
        assertThat(reply.getString("answer")).contains(text);
    }

    @Then("the answer does not contain {string}")
    public void answerDoesNotContain(String text) {
        assertThat(reply.getString("answer")).isNotBlank().doesNotContain(text);
    }

    @Then("the assistant names the item {string} for {bigdecimal} EUR")
    public void namesItem(String item, BigDecimal price) {
        assertThat(reply.getList("items.id", String.class)).containsExactly(item);
        assertThat(new BigDecimal(reply.getString("items[0].price"))).isEqualByComparingTo(price);
    }

    @Then("nothing is proposed")
    public void nothingProposed() {
        assertThat(reply.getString("proposal")).isNull();
    }

    @Then("{int} pieces of {string} are proposed")
    public void proposed(int quantity, String item) {
        assertThat(reply.getString("proposal.itemId")).isEqualTo(item);
        assertThat(reply.getInt("proposal.quantity")).isEqualTo(quantity);
    }

    @When("the customer confirms the proposal")
    public void confirms() {
        http.call(http.request(), "POST", "/api/proposals/" + reply.getString("proposal.id") + "/confirm");
        http.answerIs(200);
    }

    @Then("the customer's basket is empty")
    public void basketIsEmpty() {
        assertThat(basket().getList("items")).isEmpty();
    }

    @Then("{int} pieces of {string} are in the customer's basket")
    public void inBasket(int quantity, String item) {
        assertThat(basket().getList("items.itemId", String.class)).containsExactly(item);
        assertThat(basket().getInt("items[0].quantity")).isEqualTo(quantity);
    }

    private JsonPath basket() {
        return RestAssured.get(BASKETS + customer)
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
    }
}
