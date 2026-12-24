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
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * 30, one store for each job: the item cards (the same service on PostgreSQL or MongoDB), the basket in Valkey, the
 * search in OpenSearch. The ports are those of the subproject's compose.yaml.
 */
public class ShopSteps {

    private static final Map<String, URI> CATALOGS = Map.of(
            "PostgreSQL", URI.create("http://localhost:18300"),
            "MongoDB", URI.create("http://localhost:18304"));
    private static final String BASKETS = "http://localhost:18301/api/baskets/";
    private static final String SEARCH = "http://localhost:18302/api/search";

    private final ScenarioContext context;
    private final HttpSteps http;
    private final ComposeSteps compose;
    private String item;
    private String first;
    private String etag;
    private String basket;

    public ShopSteps(ScenarioContext context, HttpSteps http, ComposeSteps compose) {
        this.context = context;
        this.http = http;
        this.compose = compose;
    }

    @Given("the catalog on {word}")
    public void catalogOn(String store) {
        assertThat(CATALOGS).as("the catalogs of the stack").containsKey(store);
        context.useBaseUrl(CATALOGS.get(store));
    }

    @When("a sword with a blade of {double} cm is put on offer for {string} EUR")
    public void sword(double blade, String amount) {
        offer("Langschwert", "WEAPONS", amount, "{\"bladeLengthCm\":" + blade + "}");
        created();
    }

    /** The answer is left to the scenario: the card may be refused. */
    @When("an armor with a blade of {int} cm is put on offer")
    public void armorWithBlade(int blade) {
        offer("Harnisch", "ARMOR", "900.00", "{\"bladeLengthCm\":" + blade + "}");
    }

    @When("a tool named {string} is put on offer")
    public void tool(String name) {
        offer(name, "TOOLS", "45.00", "{\"handleWood\":\"Esche\"}");
        created();
    }

    @When("a tool named {string} is put on offer in the catalog on {word} too")
    public void secondTool(String name, String store) {
        first = item;
        catalogOn(store);
        tool(name);
    }

    @When("it is taken off the shelf")
    public void delete() {
        http.call(http.request(), "DELETE", "/api/items/" + item);
        http.answerIs(204);
    }

    @Then("it is among the weapons with a blade between {int} and {int} cm")
    public void amongWeapons(int from, int to) {
        assertThat(weapons(from, to)).contains(item);
    }

    @Then("it is not among the weapons with a blade between {int} and {int} cm")
    public void notAmongWeapons(int from, int to) {
        assertThat(weapons(from, to)).doesNotContain(item);
    }

    @When("two people read its card")
    public void readCard() {
        etag = http.call(http.request(), "GET", "/api/items/" + item).header("ETag");
        http.answerIs(200);
        assertThat(etag).as("ETag of the card").isNotBlank();
    }

    @When("the first one changes the price to {string} EUR")
    public void firstChangesPrice(String amount) {
        changePrice(amount);
        http.answerIs(200);
    }

    @When("the second one changes the price to {string} EUR")
    public void secondChangesPrice(String amount) {
        changePrice(amount);
    }

    @Then("the second one learns that the card has changed meanwhile")
    public void preconditionFailed() {
        http.answerIs(412);
    }

    @Then("its price history is {string}")
    public void priceHistory(String amounts) {
        List<String> history = http.call(http.request(), "GET", "/api/items/" + item + "/prices")
                .jsonPath()
                .getList("amount", String.class);
        assertThat(String.join(", ", history)).as("price history").isEqualTo(amounts);
    }

    @Given("an empty basket")
    public void emptyBasket() {
        basket = UUID.randomUUID().toString();
        item = UUID.randomUUID().toString();
        context.onCleanup(() -> RestAssured.delete(BASKETS + basket));
    }

    @When("{int} pieces are put into it")
    public void put(int pieces) {
        assertThat(add(pieces)).as("put %d pieces into the basket", pieces).isEqualTo(200);
    }

    @When("{int} people put 1 piece of the same item into it at the same time")
    public void putTogether(int people) throws Exception {
        var together = new CountDownLatch(1);
        List<Callable<Integer>> all = new ArrayList<>();
        for (int i = 0; i < people; i++) {
            all.add(() -> {
                together.await();
                return add(1);
            });
        }
        try (var pool = Executors.newFixedThreadPool(people)) {
            List<Future<Integer>> answers = all.stream().map(pool::submit).toList();
            together.countDown();
            for (Future<Integer> answer : answers) {
                assertThat(answer.get()).as("one piece put into the basket").isEqualTo(200);
            }
        }
    }

    @Then("the basket holds {int} pieces")
    public void basketHolds(int pieces) {
        assertThat(quantities()).as("pieces of the only item").containsExactly(pieces);
    }

    @Then("the basket is empty")
    public void basketIsEmpty() {
        assertThat(quantities()).isEmpty();
    }

    @Then("the basket lives for {int} minutes more")
    public void basketLives(int minutes) {
        long seconds = Long.parseLong(valkey("ttl"));
        assertThat(seconds).as("seconds the basket still lives").isBetween(minutes * 60L - 60, minutes * 60L);
    }

    /** Half an hour in a millisecond: what Valkey does at the end is the same. */
    @When("its time has run out")
    public void basketExpires() {
        assertThat(valkey("pexpire", "1")).as("the basket was there").isEqualTo("1");
        Waits.until("the basket is gone", Duration.ofSeconds(5), () -> valkey("exists"), "0"::equals);
    }

    @Then("the search for {string} finds it within {int} seconds")
    public void searchFinds(String text, int seconds) {
        Waits.until(
                "search for " + text + " finds " + item,
                Duration.ofSeconds(seconds),
                () -> found(text),
                ids -> ids.contains(item));
    }

    @Then("the search for {string} no longer finds it within {int} seconds")
    public void searchFindsNoLonger(String text, int seconds) {
        Waits.until(
                "search for " + text + " no longer finds " + item,
                Duration.ofSeconds(seconds),
                () -> found(text),
                ids -> !ids.contains(item));
    }

    @Then("the search for {string} finds only the second one within {int} seconds")
    public void searchFindsSecond(String text, int seconds) {
        searchFinds(text, seconds);
        assertThat(found(text)).as("hits for %s", text).doesNotContain(first);
    }

    private void offer(String name, String category, String amount, String attributes) {
        var body =
                "{\"name\":\"%s\",\"category\":\"%s\",\"price\":{\"amount\":\"%s\",\"currency\":\"EUR\"},\"attributes\":%s}"
                        .formatted(name, category, amount, attributes);
        http.call(http.request().contentType(ContentType.JSON).body(body), "POST", "/api/items");
    }

    private void created() {
        http.answerIs(201);
        item = context.lastResponse().jsonPath().getString("id");
        // The catalog that got the card, whatever the scenario turns to later; a card already deleted answers 404
        var card = context.baseUrl() + "/api/items/" + item;
        context.onCleanup(() -> RestAssured.delete(card));
    }

    private List<String> weapons(int from, int to) {
        http.call(
                http.request(),
                "GET",
                "/api/items?category=WEAPONS&attribute=bladeLengthCm&limit=100&from=" + from + "&to=" + to);
        http.answerIs(200);
        return context.lastResponse().jsonPath().getList("id", String.class);
    }

    private void changePrice(String amount) {
        http.call(
                http.request()
                        .contentType(ContentType.JSON)
                        .header("If-Match", etag)
                        .body("{\"amount\":\"%s\",\"currency\":\"EUR\"}".formatted(amount)),
                "PUT",
                "/api/items/" + item + "/price");
    }

    private int add(int pieces) {
        return RestAssured.given()
                .contentType(ContentType.JSON)
                .body("{\"itemId\":\"%s\",\"delta\":%d}".formatted(item, pieces))
                .post(BASKETS + basket + "/items")
                .statusCode();
    }

    private List<Integer> quantities() {
        return RestAssured.get(BASKETS + basket)
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()
                .getList("items.quantity", Integer.class);
    }

    private String valkey(String command, String... arguments) {
        List<String> line = new ArrayList<>(List.of("valkey-cli", command, "basket:" + basket));
        line.addAll(List.of(arguments));
        return compose.exec("valkey", line.toArray(String[]::new)).strip();
    }

    private static List<String> found(String text) {
        return RestAssured.given()
                .queryParam("q", text)
                .queryParam("limit", 100)
                .get(SEARCH)
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()
                .getList("items.id", String.class);
    }
}
