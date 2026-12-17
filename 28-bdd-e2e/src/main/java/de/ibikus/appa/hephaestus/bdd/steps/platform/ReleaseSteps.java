package de.ibikus.appa.hephaestus.bdd.steps.platform;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.bdd.ScenarioContext;
import de.ibikus.appa.hephaestus.bdd.steps.compose.Commands;
import de.ibikus.appa.hephaestus.bdd.steps.scripts.SubprojectLib;
import de.ibikus.appa.hephaestus.bdd.steps.wait.Waits;
import io.cucumber.java.AfterAll;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;

/**
 * 20: progressive delivery with Argo Rollouts under load, on kind. The mechanics (probe pods, faults, k6, Prometheus,
 * alert-sink) are the functions of {@code 20-progressive-delivery/scripts/lib.sh}. Releases left behind by the
 * scenarios are rolled back to the manifests once, after all scenarios.
 */
public class ReleaseSteps {

    private static final String INGRESS = System.getProperty("bdd.ingress", "http://127.0.0.1");
    private static final String HOST = "delivery.localtest.me";
    private static final String STABLE_ONLY = "inventory-stable=100 inventory-canary=0";
    private static final String LOAD = "bdd";

    private static volatile boolean releasesChanged;
    private static volatile boolean loadStarted;

    private final ScenarioContext context;
    private final SubprojectLib lib;
    private String activeBefore;
    private Instant faultsSince;

    public ReleaseSteps(ScenarioContext context, SubprojectLib lib) {
        this.context = context;
        this.lib = lib;
    }

    @Given("orders run through the gateway at {int} per second")
    public void load(int rate) {
        lib.call("probe", "gateway");
        lib.call("probe", "drill");
        if (!lib.succeeds("k6_running", LOAD)) {
            loadStarted = true;
            lib.call("k6_start", LOAD, "180m", Integer.toString(rate), "target/k6-bdd.log");
        }
        lib.call("faults_reset_all");
        context.onCleanup(() -> lib.quietly("faults_reset_all"));
    }

    @Then("stock, availability and an order answer through the ingress")
    public void api() {
        assertThat(ingress()
                        .header("API-Version", "2")
                        .get(INGRESS + "/api/stock/ANVIL-01")
                        .statusCode())
                .as("stock")
                .isEqualTo(200);
        availabilityAnswers();
        assertThat(ingress()
                        .contentType(ContentType.JSON)
                        .body("{\"lines\":[{\"sku\":\"BULK-01\",\"quantity\":1}]}")
                        .post(INGRESS + "/api/orders")
                        .statusCode())
                .as("order")
                .isEqualTo(201);
    }

    @Then("an availability request answers through the ingress")
    public void availabilityAnswers() {
        assertThat(ingress().get(INGRESS + "/api/orders/availability/BULK-01").statusCode())
                .as("availability (Ordering -> Inventory)")
                .isEqualTo(200);
    }

    @Then("the Rollout {word} is Healthy")
    public void healthy(String rollout) {
        assertThat(field(rollout, "phase")).as("phase of %s", rollout).isEqualTo("Healthy");
    }

    @Then("the route sends everything to the stable Inventory")
    public void stableOnly() {
        Waits.until(
                "route " + STABLE_ONLY, Duration.ofSeconds(60), () -> lib.call("route_weights"), STABLE_ONLY::equals);
    }

    @Given("Inventory runs {word} as the stable release")
    public void stableAt(String version) {
        releasesChanged = true;
        lib.call("set_inventory_version", version);
        lib.call(Duration.ofMinutes(6), "settle", "inventory");
        lib.call("faults_reset_all");
    }

    @When("Inventory is released as {word}")
    public void release(String version) {
        releasesChanged = true;
        lib.call("set_inventory_version", version);
    }

    @Then("the Inventory release becomes stable within {int} minutes through the canary weights {string}")
    public void becomesStable(int minutes, String weights) {
        Set<String> seen = new TreeSet<>();
        // the probe returns the phase; Degraded ends the wait at once (a good release must not abort)
        String phase = Waits.until(
                "Inventory release stable",
                Duration.ofMinutes(minutes),
                () -> {
                    seen.add(lib.call("route_weights").replaceAll(".*inventory-canary=(\\d+).*", "$1"));
                    String p = field("inventory", "phase");
                    boolean stable = p.equals("Healthy")
                            && field("inventory", "stableRS").equals(field("inventory", "currentPodHash"));
                    return stable ? "stable" : p;
                },
                p -> p.equals("stable") || p.equals("Degraded"));
        assertThat(phase)
                .as("a good release must not abort: %s", field("inventory", "message"))
                .isEqualTo("stable");
        assertThat(seen)
                .as("canary weights seen")
                .containsAll(Arrays.stream(weights.split(",\\s*")).toList());
    }

    @Then("Inventory answers {word} on {int} of {int} reads")
    public void versions(String version, int expected, int reads) {
        assertThat(lib.call("versions_seen", Integer.toString(reads)))
                .as("versions seen in %d reads", reads)
                .isEqualTo(version + " " + expected);
    }

    @Then("the analysis of this Inventory release was successful")
    public void analysisSuccessful() {
        String hash = field("inventory", "currentPodHash");
        String runs = lib.call(
                "k",
                "get",
                "analysisrun",
                "-o",
                "jsonpath={range .items[*]}{.metadata.name} {.status.phase}{\"\\n\"}{end}");
        assertThat(runs.lines().filter(l -> l.startsWith("inventory-" + hash + "-") && l.endsWith(" Successful")))
                .as("successful analysis runs of inventory-%s: %s", hash, runs)
                .isNotEmpty();
    }

    @When("its canary pods fail {int} % of the requests")
    public void canaryFaults(int percent) {
        Waits.until(
                "a Ready canary pod",
                Duration.ofSeconds(300),
                () -> lib.call("canary_ready_count"),
                n -> Integer.parseInt(n) >= 1);
        faultsOn(lib.call("inventory_ips", "canary"), percent);
    }

    @Then("the Inventory release is aborted within {int} seconds")
    public void aborted(int seconds) {
        lib.call(Duration.ofSeconds(seconds + 60), "wait_phase", "inventory", "Degraded", Integer.toString(seconds));
        assertThat(field("inventory", "abort"))
                .as("abort of a Degraded rollout")
                .isEqualTo("true");
    }

    @When("Ordering is released blue-green")
    public void blueGreen() {
        releasesChanged = true;
        activeBefore = activeOrdering();
        lib.call("set_ordering_mark", "bdd-" + Instant.now().getEpochSecond());
    }

    @Then("the Ordering release is Healthy within {int} seconds")
    public void orderingHealthy(int seconds) {
        lib.call(Duration.ofSeconds(seconds + 60), "wait_phase", "ordering", "Healthy", Integer.toString(seconds));
    }

    @Then("the active Ordering Service points to the new pods")
    public void switched() {
        assertThat(activeOrdering()).as("active Service selector").isNotBlank().isNotEqualTo(activeBefore);
    }

    @Then("the preview analysis of Ordering passed")
    public void previewPassed() {
        String last = lib.call(
                        "k",
                        "get",
                        "analysisrun",
                        "--sort-by=.metadata.creationTimestamp",
                        "-o",
                        "jsonpath={range .items[*]}{.metadata.name} {.status.phase}{\"\\n\"}{end}")
                .lines()
                .filter(l -> l.startsWith("ordering-"))
                .reduce((a, b) -> b)
                .orElse("");
        assertThat(last).as("last analysis run of Ordering").endsWith(" Successful");
    }

    @Given("no page alert of Inventory is active within {int} seconds")
    public void quietAlert(int seconds) {
        Waits.until(
                "no active page alert",
                Duration.ofSeconds(seconds),
                () -> lib.call("prom", "ALERTS{alertname=\"InventoryAvailability\",sloth_severity=\"page\"}"),
                String::isEmpty);
    }

    @When("every Inventory pod fails {int} % of the requests")
    public void allFaults(int percent) {
        assertThat(lib.succeeds("k6_running", LOAD))
                .as("the k6 load still runs (no traffic, no SLI)")
                .isTrue();
        faultsSince = Instant.now();
        faultsOn(lib.call("inventory_ips"), percent);
    }

    @When("the Inventory faults are reset")
    public void resetFaults() {
        lib.call("faults_reset_all");
        faultsSince = Instant.now();
    }

    @Then("alert-sink receives the page alert as {word} within {int} seconds")
    public void sink(String status, int seconds) {
        Instant since = faultsSince;
        Waits.until(
                "page alert " + status + " at alert-sink",
                Duration.ofSeconds(seconds),
                () -> lib.succeeds(
                        "sink_seen",
                        Long.toString(Duration.between(since, Instant.now()).toSeconds() + 5),
                        status),
                Boolean::booleanValue);
    }

    @AfterAll
    public static void backToTheManifests() {
        if (!releasesChanged && !loadStarted) {
            return;
        }
        SubprojectLib lib = new SubprojectLib(new Commands());
        lib.quietly("k6_stop", LOAD);
        lib.quietly("faults_reset_all");
        if (releasesChanged) {
            lib.quietly("set_inventory_version", "v1");
            lib.quietly("set_ordering_mark", "");
            lib.quietly("settle", "inventory");
            lib.quietly("settle", "ordering");
        }
    }

    private void faultsOn(String ips, int percent) {
        String rate = Double.toString(percent / 100.0);
        assertThat(ips.lines().toList()).as("Inventory pod IPs").isNotEmpty();
        ips.lines().forEach(ip -> lib.call("faults_on", ip.strip(), rate, "0"));
        context.onCleanup(() -> lib.quietly("faults_reset_all"));
    }

    private String activeOrdering() {
        return lib.call("k", "get", "svc", "ordering", "-o", "jsonpath={.spec.selector.rollouts-pod-template-hash}");
    }

    private String field(String rollout, String name) {
        return lib.call("rollout_field", rollout, name);
    }

    private static RequestSpecification ingress() {
        return RestAssured.given().header("Host", HOST);
    }
}
