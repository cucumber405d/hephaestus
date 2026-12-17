package de.ibikus.appa.hephaestus.bdd.steps.http;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.bdd.ScenarioContext;
import de.ibikus.appa.hephaestus.bdd.steps.wait.Timer;
import io.cucumber.java.BeforeAll;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import io.restassured.config.HttpClientConfig;
import io.restassured.config.RestAssuredConfig;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.time.Duration;
import java.util.Map;

/** Technique: plain HTTP calls against the subproject's entry point and checks of the last answer. */
public class HttpSteps {

    private final ScenarioContext context;

    public HttpSteps(ScenarioContext context) {
        this.context = context;
    }

    /**
     * Loads REST Assured once, so the first timed call does not pay for class loading, and sets the timeouts of every
     * call made through {@code RestAssured.given()} (steps with longer calls set their own).
     */
    @BeforeAll
    public static void warmUp() {
        RestAssured.config = defaultConfig();
        RestAssured.given().baseUri("http://localhost").relaxedHTTPSValidation();
    }

    /** 10 s to connect, 120 s for an answer: a server that accepts and never answers fails the step, naming the call. */
    static RestAssuredConfig defaultConfig() {
        return RestAssuredConfig.config()
                .httpClient(HttpClientConfig.httpClientConfig()
                        .setParam("http.connection.timeout", 10_000)
                        .setParam("http.socket.timeout", 120_000));
    }

    @When("I call GET {string}")
    public void get(String path) {
        call(request(), "GET", path);
    }

    @When("I call GET {string} with header {string}")
    public void getWithHeader(String path, String header) {
        String[] nameValue = splitHeader(header);
        call(request().header(nameValue[0], nameValue[1]), "GET", path);
    }

    @When("I call POST {string} with body:")
    public void post(String path, String body) {
        call(request().contentType(ContentType.JSON).body(body), "POST", path);
    }

    @Then("the answer is {int}")
    public void answerIs(int status) {
        Response response = context.lastResponse();
        assertThat(response.statusCode())
                .as("status of the last answer; body: %s", response.asString())
                .isEqualTo(status);
    }

    @Then("the answer has header {string}")
    public void answerHasHeader(String header) {
        Response response = context.lastResponse();
        if (header.contains(":")) {
            String[] nameValue = splitHeader(header);
            assertThat(response.header(nameValue[0]))
                    .as("header %s; all headers: %s", nameValue[0], response.headers())
                    .isEqualTo(nameValue[1]);
        } else {
            assertThat(response.header(header))
                    .as("header %s; all headers: %s", header, response.headers())
                    .isNotNull();
        }
    }

    /** A top-level field of a JSON object answer is absent (not merely null). */
    @Then("the answer has no field {string}")
    public void answerHasNoField(String field) {
        Map<String, Object> body = context.lastResponse().jsonPath().getMap("$");
        assertThat(body).as("JSON answer").doesNotContainKey(field);
    }

    /** A field of the JSON answer, as text (JSON path, e.g. {@code available} or {@code lines[0].sku}). */
    @Then("the answer field {string} is {string}")
    public void answerFieldIs(String field, String expected) {
        Response response = context.lastResponse();
        assertThat(response.jsonPath().getString(field))
                .as("field %s of %s", field, response.asString())
                .isEqualTo(expected);
    }

    @Then("the answer came within {int} seconds")
    public void answerCameWithin(int seconds) {
        assertThat(context.lastDuration())
                .as("duration of the last call")
                .isLessThanOrEqualTo(Duration.ofSeconds(seconds));
    }

    /** A request against the scenario's base URL; other step classes build on it. */
    public RequestSpecification request() {
        return RestAssured.given()
                .baseUri(context.baseUrl().toString())
                .redirects()
                .follow(false);
    }

    /** Sends the request, measures only the call, and remembers the answer. */
    public Response call(RequestSpecification spec, String method, String path) {
        Timer.Timed<Response> timed = Timer.time(() -> spec.request(method, path));
        context.remember(timed.value(), timed.duration());
        return timed.value();
    }

    private static String[] splitHeader(String header) {
        int colon = header.indexOf(':');
        if (colon < 1) {
            throw new IllegalArgumentException("Header must be 'Name: value', got: " + header);
        }
        return new String[] {
            header.substring(0, colon).trim(), header.substring(colon + 1).trim()
        };
    }
}
