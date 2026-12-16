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
import io.restassured.response.Response;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 09: Ordering publishes OrderPlaced to Kafka, the notification service consumes it (retries, a dead-letter topic,
 * deduplication); the consumer group and a share group are scaled with Docker Compose. Faults and extra instances
 * are removed after the scenario.
 */
public class NotificationSteps {

    private static final String NOTIFY = System.getProperty("bdd.url.notification", "http://localhost:8091");

    private final ScenarioContext context;
    private final HttpSteps http;
    private final ComposeSteps compose;
    private final Map<String, List<String>> orders = new HashMap<>();
    private final Map<String, Instant> orderedAt = new HashMap<>();
    private int duplicatesBefore;

    public NotificationSteps(ScenarioContext context, HttpSteps http, ComposeSteps compose) {
        this.context = context;
        this.http = http;
        this.compose = compose;
    }

    @When("{word} orders an anvil")
    public void order(String customer) {
        Response response = http.call(
                http.request()
                        .contentType(ContentType.JSON)
                        .body("{\"customerId\":\"%s\",\"lines\":[{\"sku\":\"ANVIL-01\",\"quantity\":1}]}"
                                .formatted(customer)),
                "POST",
                "/api/orders");
        http.answerIs(201);
        orders.computeIfAbsent(customer, c -> new ArrayList<>())
                .add(response.jsonPath().getString("id"));
        orderedAt.put(customer, Instant.now());
    }

    @When("{word} orders an anvil {int} times")
    public void orderTimes(String customer, int times) {
        for (int i = 0; i < times; i++) {
            order(customer);
        }
    }

    @When("{int} customers order an anvil each")
    public void manyCustomers(int customers) {
        for (int i = 1; i <= customers; i++) {
            order("share-" + i);
        }
    }

    @Then("{word} is notified {int} time(s) within {int} seconds")
    public void notified(String customer, int times, int seconds) {
        Waits.until(
                customer + " notified " + times + " time(s)",
                Duration.ofSeconds(seconds),
                () -> notifiedOrders(customer).size(),
                n -> n == times);
    }

    @Then("{word} is notified {int} time(s)")
    public void notifiedNow(String customer, int times) {
        assertThat(notifiedOrders(customer)).as("notifications of %s", customer).hasSize(times);
    }

    @Then("{word}'s notifications come in the order of the orders")
    public void inOrder(String customer) {
        assertThat(notifiedOrders(customer))
                .as("notified order ids of %s", customer)
                .isEqualTo(orders.get(customer));
    }

    @Then("the notification came at least {int} seconds after {word}'s order")
    public void notLaterThan(int seconds, String customer) {
        assertThat(Duration.between(orderedAt.get(customer), Instant.now()))
                .as("time from %s's order to the notification (retries with backoff)", customer)
                .isGreaterThanOrEqualTo(Duration.ofSeconds(seconds));
    }

    @Then("{word} is still not notified after {int} seconds")
    public void stillNotNotified(String customer, int seconds) throws InterruptedException {
        Thread.sleep(Duration.ofSeconds(seconds));
        assertThat(notifiedOrders(customer)).as("notifications of %s", customer).isEmpty();
    }

    @Given("notifications fail {int} times before they succeed")
    public void transientFailures(int failures) {
        faults(NOTIFY, "{\"failCustomers\":[],\"transientFailures\":%d,\"delayMs\":0}".formatted(failures));
    }

    @Given("notifications for {word} fail every time")
    public void permanentFailure(String customer) {
        faults(NOTIFY, "{\"failCustomers\":[\"%s\"],\"transientFailures\":0,\"delayMs\":0}".formatted(customer));
    }

    @When("the fault is fixed and the dead letters are replayed")
    public void replay() {
        RestAssured.delete(NOTIFY + "/admin/faults");
        int replayed = RestAssured.post(NOTIFY + "/admin/dlt/replay").jsonPath().getInt("replayed");
        assertThat(replayed).as("events replayed from the dead-letter topic").isGreaterThanOrEqualTo(1);
    }

    @When("{word}'s last order is published again")
    public void republish(String customer) {
        duplicatesBefore = stat(NOTIFY, "duplicates");
        List<String> ids = orders.get(customer);
        http.call(http.request(), "POST", "/admin/republish/" + ids.getLast());
        http.answerIs(202);
    }

    @Then("the notification service counts a duplicate within {int} seconds")
    public void duplicateCounted(int seconds) {
        Waits.until(
                "a duplicate counted (before: " + duplicatesBefore + ")",
                Duration.ofSeconds(seconds),
                () -> stat(NOTIFY, "duplicates"),
                n -> n > duplicatesBefore);
    }

    @When("the notification service runs {int} instances")
    public void scale(int instances) {
        context.onCleanup(() -> compose.compose("up", "-d", "--scale", "notification=1", "notification"));
        compose.compose("up", "-d", "--scale", "notification=" + instances, "notification");
        waitReady("notification");
        sleep(Duration.ofSeconds(10)); // the group rebalances
    }

    @Then("each of the {int} instances owns one of the {int} partitions")
    public void eachOwnsOne(int instances, int partitions) {
        List<String> owned = new ArrayList<>();
        int owners = 0;
        for (String url : instances("notification")) {
            List<Integer> p = RestAssured.get(url + "/admin/stats").jsonPath().getList("partitions", Integer.class);
            if (p != null && !p.isEmpty()) {
                owners++;
                p.forEach(n -> owned.add(n.toString()));
            }
        }
        assertThat(owners).as("instances owning a partition (%s)", owned).isEqualTo(instances);
        assertThat(owned).as("partitions, once each").hasSize(partitions).doesNotHaveDuplicates();
    }

    @Then("{int} instances own no partition")
    public void idle(int idle) {
        long none = instances("notification").stream()
                .filter(url -> {
                    List<Integer> p =
                            RestAssured.get(url + "/admin/stats").jsonPath().getList("partitions", Integer.class);
                    return p == null || p.isEmpty();
                })
                .count();
        assertThat(none).as("idle members (more members than partitions)").isEqualTo(idle);
    }

    @When("the share group runs {int} members, each taking {int} ms per event")
    public void shareGroup(int members, int millis) {
        context.onCleanup(() -> compose.compose("--profile", "share", "rm", "-sf", "notification-share"));
        compose.compose("--profile", "share", "up", "-d", "--scale", "notification-share=" + members);
        waitReady("notification-share");
        sleep(Duration.ofSeconds(10)); // members join; a new share group starts at the latest offset
        for (String url : instances("notification-share")) {
            faults(url, "{\"failCustomers\":[],\"transientFailures\":0,\"delayMs\":%d}".formatted(millis));
        }
    }

    @Then("within {int} seconds the share group handled at least {int} events on at least {int} members")
    public void shareGroupHandled(int seconds, int events, int members) {
        sleep(Duration.ofSeconds(seconds));
        int total = 0;
        int busy = 0;
        for (String url : instances("notification-share")) {
            int n = stat(url, "processed");
            total += n;
            if (n > 0) {
                busy++;
            }
        }
        assertThat(total).as("events handled by the share group").isGreaterThanOrEqualTo(events);
        assertThat(busy)
                .as("members with work (a classic group gives work to at most 3)")
                .isGreaterThanOrEqualTo(members);
    }

    private List<String> notifiedOrders(String customer) {
        return RestAssured.get(NOTIFY + "/api/notifications?customerId=" + customer)
                .jsonPath()
                .getList("orderId", String.class);
    }

    private void faults(String url, String json) {
        context.onCleanup(() -> RestAssured.delete(url + "/admin/faults"));
        RestAssured.given()
                .contentType(ContentType.JSON)
                .body(json)
                .put(url + "/admin/faults")
                .then()
                .statusCode(org.hamcrest.Matchers.lessThan(300));
    }

    private static int stat(String url, String field) {
        Integer value = RestAssured.get(url + "/admin/stats").jsonPath().get(field);
        return value == null ? 0 : value;
    }

    /** The base URLs of the running instances of a service: its host ports, asked from Compose per replica. */
    private List<String> instances(String service) {
        int count = (int) compose.compose("--profile", "share", "ps", "-q", service)
                .lines()
                .filter(l -> !l.isBlank())
                .count();
        List<String> urls = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            String port = compose.compose("--profile", "share", "port", "--index", Integer.toString(i), service, "8080")
                    .strip();
            urls.add("http://localhost:" + port.substring(port.lastIndexOf(':') + 1));
        }
        return urls;
    }

    private void waitReady(String service) {
        for (String url : instances(service)) {
            Waits.until(
                    url + " ready",
                    Duration.ofSeconds(180),
                    () -> RestAssured.get(url + "/actuator/health/readiness").statusCode(),
                    code -> code == 200);
        }
    }

    private static void sleep(Duration d) {
        try {
            Thread.sleep(d);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
