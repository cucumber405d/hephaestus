package de.ibikus.appa.hephaestus.bdd.steps.platform;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.bdd.steps.domain.SagaSteps;
import de.ibikus.appa.hephaestus.bdd.steps.wait.Waits;
import io.cucumber.java.en.Then;
import io.restassured.RestAssured;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 11: the saga's telemetry — one trace per order in Tempo (with the services it went through), metrics in
 * Prometheus, logs in Loki found by trace id, and Grafana's provisioned dashboard and alert rule.
 */
public class TelemetrySteps {

    private static final String TEMPO = System.getProperty("bdd.url.tempo", "http://127.0.0.1:3200");
    private static final String PROMETHEUS = System.getProperty("bdd.url.prometheus", "http://127.0.0.1:9190");
    private static final String LOKI = System.getProperty("bdd.url.loki", "http://127.0.0.1:3100");
    private static final String GRAFANA = System.getProperty("bdd.url.grafana", "http://127.0.0.1:3000");
    private static final Pattern TRACE_ID = Pattern.compile("\"traceID\":\"([0-9a-f]+)\"");
    private static final Pattern SERVICE =
            Pattern.compile("\"key\":\"service.name\",\"value\":\\{\"stringValue\":\"([^\"]+)\"");

    private final SagaSteps saga;
    private final Map<String, String> traces = new HashMap<>();

    public TelemetrySteps(SagaSteps saga) {
        this.saga = saga;
    }

    @Then("the {word} order is one trace with spans of {string}")
    public void oneTrace(String style, String services) {
        Set<String> wanted = new TreeSet<>(Arrays.asList(services.split(" ")));
        String orderId = saga.id(style);
        String trace = Waits.until(
                "order " + orderId + " (" + style + "): one trace with spans of " + wanted,
                Duration.ofSeconds(120),
                () -> {
                    List<String> ids = traceIds(orderId);
                    if (ids.size() != 1) {
                        return "traces " + ids;
                    }
                    Set<String> seen = services(ids.getFirst());
                    return seen.containsAll(wanted) ? ids.getFirst() : "trace " + ids.getFirst() + " with " + seen;
                },
                found -> found.matches("[0-9a-f]{32}"));
        traces.put(style, trace);
    }

    @Then("the timeout of the {word} order is inside its single trace")
    public void timeoutInTrace(String style) {
        String orderId = saga.id(style);
        String trace = Waits.until(
                "order " + orderId + ": the saga timeout continues its single trace",
                Duration.ofSeconds(60),
                () -> {
                    List<String> ids = traceIds(orderId);
                    if (ids.size() == 1
                            && RestAssured.get(TEMPO + "/api/traces/" + ids.getFirst())
                                    .asString()
                                    .contains("\"name\":\"saga timeout\"")) {
                        return ids.getFirst();
                    }
                    return "traces " + ids;
                },
                found -> found.matches("[0-9a-f]{32}"));
        traces.put(style, trace);
    }

    @Then("Loki finds ordering's logs by the trace of the {word} order")
    public void lokiByTrace(String style) {
        String trace = traces.get(style);
        assertThat(trace)
                .as("the trace of the %s order was found in this scenario", style)
                .isNotNull();
        Waits.until(
                "ordering's logs with trace id " + trace + " in Loki",
                Duration.ofSeconds(60),
                () -> RestAssured.given()
                        .queryParam("query", "{service_name=\"ordering\"} | trace_id=\"" + trace + "\"")
                        .queryParam("start", (Instant.now().getEpochSecond() - 3600) + "000000000")
                        .queryParam("limit", "5")
                        .get(LOKI + "/loki/api/v1/query_range")
                        .asString(),
                body -> body.contains("\"values\":[["));
    }

    @Then("Prometheus has {string} within {int} seconds")
    public void prometheusHas(String query, int seconds) {
        Waits.until(
                "Prometheus: " + query,
                Duration.ofSeconds(seconds),
                () -> RestAssured.given()
                        .queryParam("query", query)
                        .get(PROMETHEUS + "/api/v1/query")
                        .asString(),
                body -> body.contains("\"result\":[{"));
    }

    @Then("Grafana has the dashboard {string} and the alert rule {string}")
    public void grafanaProvisioned(String dashboardUid, String alertTitle) {
        String dashboards = RestAssured.given()
                .auth()
                .preemptive()
                .basic("admin", "admin")
                .queryParam("query", "Saga")
                .get(GRAFANA + "/api/search")
                .asString();
        assertThat(dashboards).as("Grafana dashboards").contains("\"uid\":\"" + dashboardUid + "\"");
        String rules = RestAssured.given()
                .auth()
                .preemptive()
                .basic("admin", "admin")
                .get(GRAFANA + "/api/v1/provisioning/alert-rules")
                .asString();
        assertThat(rules).as("Grafana alert rules").contains("\"title\":\"" + alertTitle + "\"");
    }

    /** The trace ids of an order's spans (Tempo drops leading zeros: padded back to 32 hex digits). */
    private static List<String> traceIds(String orderId) {
        long now = Instant.now().getEpochSecond();
        String body = RestAssured.given()
                .queryParam("q", "{ span.order.id = \"" + orderId + "\" }")
                .queryParam("start", now - 3600)
                .queryParam("end", now + 60)
                .queryParam("limit", 20)
                .get(TEMPO + "/api/search")
                .asString();
        Set<String> ids = new TreeSet<>();
        Matcher m = TRACE_ID.matcher(body);
        while (m.find()) {
            ids.add("0".repeat(Math.max(0, 32 - m.group(1).length())) + m.group(1));
        }
        return List.copyOf(ids);
    }

    private static Set<String> services(String traceId) {
        Set<String> services = new TreeSet<>();
        Matcher m = SERVICE.matcher(
                RestAssured.get(TEMPO + "/api/traces/" + traceId).asString());
        while (m.find()) {
            services.add(m.group(1));
        }
        return services;
    }
}
