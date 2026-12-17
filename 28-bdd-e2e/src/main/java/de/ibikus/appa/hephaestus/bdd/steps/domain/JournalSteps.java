package de.ibikus.appa.hephaestus.bdd.steps.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.bdd.steps.compose.ComposeSteps;
import de.ibikus.appa.hephaestus.bdd.steps.wait.Waits;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 16: Forge's state is its event journal. A work order is taken by one smith; projections catch up to the journal
 * head; the stock ledger equals a fold of the journal, also "at" a moment in the past (by Forge's database clock:
 * the host clock of Docker Desktop's VM can be seconds off).
 */
public class JournalSteps {

    private static final String FORGE = CustomOrderSteps.FORGE;

    private final CustomOrderSteps orders;
    private final ComposeSteps compose;
    private String workOrder;
    private Instant beforeOrders;

    public JournalSteps(CustomOrderSteps orders, ComposeSteps compose) {
        this.orders = orders;
        this.compose = compose;
    }

    @Given("the moment before the first order is noted")
    public void noteMoment() {
        beforeOrders = dbNow(0);
    }

    @Then("the order's work order cannot be started without a smith")
    public void startWithoutSmith() {
        workOrder = orders.workOrderOf(orders.orderId());
        assertThat(RestAssured.post(FORGE + "/api/work-orders/" + workOrder + "/start")
                        .statusCode())
                .as("start %s without a smith", workOrder)
                .isEqualTo(400);
    }

    @When("smith {word} starts the work order")
    public void smithStarts(String smith) {
        assertThat(start(smith)).as("%s starts %s", smith, workOrder).isEqualTo(200);
    }

    @Then("smith {word} cannot start it too")
    public void secondSmith(String smith) {
        assertThat(start(smith))
                .as("%s starts %s as the second smith", smith, workOrder)
                .isEqualTo(409);
    }

    @When("the work order is completed")
    public void complete() {
        assertThat(RestAssured.post(FORGE + "/api/work-orders/" + workOrder + "/complete")
                        .statusCode())
                .as("complete %s", workOrder)
                .isEqualTo(200);
    }

    @Then("the projections {string} reach the journal head without errors within {int} seconds")
    public void projectionsCaughtUp(String names, int seconds) {
        Set<String> wanted = Arrays.stream(names.split(",")).map(String::strip).collect(Collectors.toSet());
        Waits.until(
                "projections " + wanted + " at the journal head",
                Duration.ofSeconds(seconds),
                () -> RestAssured.get(FORGE + "/admin/projections").jsonPath().<Map<String, Object>>getList("$"),
                (List<Map<String, Object>> all) -> all.stream()
                                .map(p -> (String) p.get("name"))
                                .collect(Collectors.toSet())
                                .containsAll(wanted)
                        && all.stream()
                                .allMatch(p ->
                                        ((Number) p.get("lag")).longValue() == 0 && "".equals(p.get("lastError"))));
    }

    @Then("smith {word} has {int} done in the smith-load projection")
    public void smithLoad(String smith, int done) {
        String value = compose.exec(
                        "postgres-forge",
                        "psql",
                        "-U",
                        "forge",
                        "-d",
                        "forge",
                        "-Atc",
                        "select done from read.smith_load where smith = '" + smith + "'")
                .strip();
        assertThat(value).as("smith-load of %s", smith).isEqualTo(Integer.toString(done));
    }

    @Then("the stock ledger of {string} equals the fold of the journal")
    public void ledgerEqualsFold(String sku) {
        int ledger = onHand(sku, null);
        int folded = onHand(sku, dbNow(60));
        assertThat(ledger).as("%s: ledger vs. journal fold", sku).isEqualTo(folded);
    }

    @Then("the stock of {string} before the first order was {int}")
    public void stockBefore(String sku, int expected) {
        assertThat(beforeOrders)
                .as("the moment before the first order was noted")
                .isNotNull();
        assertThat(onHand(sku, beforeOrders)).as("%s at %s", sku, beforeOrders).isEqualTo(expected);
    }

    private int start(String smith) {
        return RestAssured.post(FORGE + "/api/work-orders/" + workOrder + "/start?smith=" + smith)
                .statusCode();
    }

    private static int onHand(String sku, Instant at) {
        var request = RestAssured.given();
        if (at != null) {
            request.queryParam("at", at.toString());
        }
        return request.get(FORGE + "/api/stock/" + sku)
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()
                .getInt("onHand");
    }

    /** Forge's database clock plus some seconds (epoch seconds: no quotes in the command line, see Commands). */
    private Instant dbNow(int plusSeconds) {
        String epoch = compose.exec(
                        "postgres-forge",
                        "psql",
                        "-U",
                        "forge",
                        "-d",
                        "forge",
                        "-Atc",
                        "select extract(epoch from clock_timestamp())")
                .strip();
        BigDecimal seconds = new BigDecimal(epoch);
        long millis = seconds.movePointRight(3).longValue();
        return Instant.ofEpochMilli(millis).plusSeconds(plusSeconds).truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
    }
}
