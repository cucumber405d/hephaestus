package de.ibikus.appa.hephaestus.bdd.steps.platform;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.bdd.ScenarioContext;
import de.ibikus.appa.hephaestus.bdd.Settings;
import de.ibikus.appa.hephaestus.bdd.steps.compose.Commands;
import de.ibikus.appa.hephaestus.bdd.steps.kube.Kube;
import de.ibikus.appa.hephaestus.bdd.steps.wait.LogWait;
import de.ibikus.appa.hephaestus.bdd.steps.wait.Timer;
import de.ibikus.appa.hephaestus.bdd.steps.wait.Waits;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.fabric8.kubernetes.api.model.GenericKubernetesResource;
import io.fabric8.kubernetes.api.model.Pod;
import io.fabric8.kubernetes.api.model.PodBuilder;
import io.fabric8.kubernetes.client.dsl.base.ResourceDefinitionContext;
import io.restassured.RestAssured;
import io.restassured.config.HttpClientConfig;
import io.restassured.config.RestAssuredConfig;
import io.restassured.response.Response;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 26 on Knative: services at zero, cold and warm starts, a burst from inside the cluster, revisions with a traffic
 * split and a tag route, and an event that wakes a function. Requests go to the ingress with the Knative host name.
 */
public class KnativeSteps {

    static final String NS = "hephaestus-26";
    static final String DOMAIN = "hephaestus-26.knative.localtest.me";
    private static final ResourceDefinitionContext KSVC = new ResourceDefinitionContext.Builder()
            .withGroup("serving.knative.dev")
            .withVersion("v1")
            .withPlural("services")
            .withNamespaced(true)
            .build();
    private static final ResourceDefinitionContext BROKER = new ResourceDefinitionContext.Builder()
            .withGroup("eventing.knative.dev")
            .withVersion("v1")
            .withPlural("brokers")
            .withNamespaced(true)
            .build();

    private final ScenarioContext context;
    private final Kube kube;
    private final Commands commands;
    private final String ingress = System.getProperty("bdd.ingress", "http://127.0.0.1");
    private String eventId;
    private Instant eventSent;

    public KnativeSteps(ScenarioContext context, Kube kube, Commands commands) {
        this.context = context;
        this.kube = kube;
        this.commands = commands;
    }

    @Given("{string} is at zero within {int} seconds")
    public void atZero(String service, int seconds) {
        Waits.until(
                service + " at zero pods",
                Duration.ofSeconds(seconds),
                () -> pods(service).size(),
                n -> n == 0);
    }

    @Then("the first request to {string} answers 200 and a second one is faster")
    public void coldThenWarm(String service) {
        Timer.Timed<Integer> cold =
                Timer.time(() -> get(service, "/api/categories").statusCode());
        assertThat(cold.value()).as("%s: first request from zero", service).isEqualTo(200);
        Timer.Timed<Integer> warm =
                Timer.time(() -> get(service, "/api/categories").statusCode());
        assertThat(warm.value()).as("%s: second request", service).isEqualTo(200);
        System.out.printf("      %s from zero: %.3f s, then warm: %.3f s%n", service, seconds(cold), seconds(warm));
        assertThat(warm.duration())
                .as("%s: the warm request is faster than the cold one", service)
                .isLessThan(cold.duration());
    }

    /** The load comes from inside the cluster (fortio, keep-alive connections): the autoscaler counts requests in flight. */
    @When("{int} connections load {string} for {int} seconds from inside the cluster")
    public void burst(int connections, String service, int seconds) {
        context.onCleanup(
                () -> kube.client().pods().inNamespace(NS).withName("burst").delete());
        kube.client()
                .pods()
                .inNamespace(NS)
                .resource(new PodBuilder()
                        .withNewMetadata()
                        .withName("burst")
                        .endMetadata()
                        .withNewSpec()
                        .withRestartPolicy("Never")
                        .addNewContainer()
                        .withName("fortio")
                        .withImage("fortio/fortio:1.77.0")
                        .withArgs(
                                "load",
                                "-quiet",
                                "-c",
                                Integer.toString(connections),
                                "-qps",
                                "0",
                                "-t",
                                seconds + "s",
                                "http://" + service + "." + NS + ".svc.cluster.local/api/categories")
                        .endContainer()
                        .endSpec()
                        .build())
                .create();
    }

    @Then("{string} scales beyond {int} pod within {int} seconds")
    public void scalesBeyond(String service, int pods, int seconds) {
        int peak = 0;
        Instant end = Instant.now().plusSeconds(seconds);
        while (Instant.now().isBefore(end)) {
            peak = Math.max(peak, pods(service).size());
            sleep(Duration.ofSeconds(2));
        }
        System.out.printf("      %s peak: %d pods%n", service, peak);
        assertThat(peak).as("peak pods of %s", service).isGreaterThan(pods);
    }

    @When("the revisions v1 and v2 of {string} are applied, v2 with the tag {string}")
    public void revisions(String service, String tag) {
        context.onCleanup(() -> kube.client()
                .genericKubernetesResources(KSVC)
                .inNamespace(NS)
                .withName(service)
                .delete());
        kubectlApply("26-knative/revisions/v1.yaml");
        Waits.until("%s Ready".formatted(service), Duration.ofSeconds(300), () -> ready(service), r -> r);
        kubectlApply("26-knative/revisions/v2.yaml");
        Waits.until(
                "%s v2 Ready with tag %s".formatted(service, tag),
                Duration.ofSeconds(300),
                () -> ready(service) && (service + "-v2").equals(taggedRevision(service, tag)),
                r -> r);
    }

    @Then("{int} to {int} of {int} requests to {string} reach revision {string}")
    public void split(int min, int max, int requests, String service, String revision) {
        int hits = 0;
        for (int i = 0; i < requests; i++) {
            if (get(service, "/actuator/info").asString().contains("\"revision\":\"" + revision + "\"")) {
                hits++;
            }
        }
        System.out.printf("      %s got %d of %d requests%n", revision, hits, requests);
        assertThat(hits).as("requests reaching %s", revision).isBetween(min, max);
    }

    @Then("the tag route {string} answers only with revision {string}")
    public void tagRoute(String host, String revision) {
        assertThat(get(host, "/actuator/info").asString()).contains("\"revision\":\"" + revision + "\"");
    }

    @When("an event is sent to the broker")
    public void sendEvent() {
        GenericKubernetesResource broker = kube.client()
                .genericKubernetesResources(BROKER)
                .inNamespace(NS)
                .withName("default")
                .get();
        String url = (String) broker.get("status", "address", "url");
        eventId = "e2e-" + Instant.now().getEpochSecond();
        eventSent = Instant.now().minusSeconds(1);
        context.onCleanup(() ->
                kube.client().pods().inNamespace(NS).withName("send-event").delete());
        kube.client()
                .pods()
                .inNamespace(NS)
                .resource(new PodBuilder()
                        .withNewMetadata()
                        .withName("send-event")
                        .endMetadata()
                        .withNewSpec()
                        .withRestartPolicy("Never")
                        .addNewContainer()
                        .withName("curl")
                        .withImage("curlimages/curl:8.11.1")
                        .withArgs(
                                "-s",
                                "-o",
                                "/dev/null",
                                "-w",
                                "%{http_code}",
                                "-X",
                                "POST",
                                url,
                                "-H",
                                "ce-specversion: 1.0",
                                "-H",
                                "ce-id: " + eventId,
                                "-H",
                                "ce-source: /hephaestus/e2e",
                                "-H",
                                "ce-type: de.ibikus.hephaestus.forge.maintenance",
                                "-H",
                                "content-type: text/plain",
                                "-d",
                                "furnace-7")
                        .endContainer()
                        .endSpec()
                        .build())
                .create();
        Waits.until(
                "the event sender finished",
                Duration.ofSeconds(120),
                () -> {
                    Pod p = kube.client()
                            .pods()
                            .inNamespace(NS)
                            .withName("send-event")
                            .get();
                    return p.getStatus().getPhase();
                },
                "Succeeded"::equals);
        String code = kube.client()
                .pods()
                .inNamespace(NS)
                .withName("send-event")
                .getLog()
                .strip();
        assertThat(code).as("the Broker's answer to the event").isEqualTo("202");
    }

    @Then("{string} wakes from zero and logs the event within {int} seconds")
    public void wakesAndLogs(String function, int seconds) {
        try {
            LogWait.until(
                    function,
                    Duration.ofSeconds(seconds),
                    () -> logs(function, "inspector"),
                    "inspected id=" + eventId);
        } catch (AssertionError e) {
            throw new AssertionError(e.getMessage() + "\nmt-broker-filter (last lines):\n" + brokerFilterTail(), e);
        }
        Instant created = Instant.parse(pods(function).getFirst().getMetadata().getCreationTimestamp());
        assertThat(created)
                .as("the pod of %s was created after the event was sent (%s): it woke from zero", function, eventSent)
                .isAfterOrEqualTo(eventSent.minusSeconds(1));
    }

    private Response get(String hostOrService, String path) {
        String host = hostOrService.contains(".") ? hostOrService : hostOrService + "." + DOMAIN;
        return RestAssured.given()
                .config(RestAssuredConfig.config()
                        .httpClient(HttpClientConfig.httpClientConfig()
                                .setParam("http.socket.timeout", 120_000)
                                .setParam("http.connection.timeout", 120_000)))
                .baseUri(ingress)
                .header("Host", host)
                .get(path);
    }

    private List<Pod> pods(String service) {
        return kube.client()
                .pods()
                .inNamespace(NS)
                .withLabel("serving.knative.dev/service", service)
                .list()
                .getItems();
    }

    private boolean ready(String service) {
        GenericKubernetesResource ksvc = kube.client()
                .genericKubernetesResources(KSVC)
                .inNamespace(NS)
                .withName(service)
                .get();
        if (ksvc == null) {
            return false;
        }
        List<Map<String, Object>> conditions = ksvc.get("status", "conditions");
        return conditions != null
                && conditions.stream().anyMatch(c -> "Ready".equals(c.get("type")) && "True".equals(c.get("status")));
    }

    private String taggedRevision(String service, String tag) {
        GenericKubernetesResource ksvc = kube.client()
                .genericKubernetesResources(KSVC)
                .inNamespace(NS)
                .withName(service)
                .get();
        List<Map<String, Object>> traffic = ksvc == null ? null : ksvc.get("status", "traffic");
        return traffic == null
                ? null
                : traffic.stream()
                        .filter(t -> tag.equals(t.get("tag")))
                        .map(t -> (String) t.get("revisionName"))
                        .findFirst()
                        .orElse(null);
    }

    private String logs(String service, String container) {
        return pods(service).stream()
                .map(p -> kube.client()
                        .pods()
                        .inNamespace(NS)
                        .withName(p.getMetadata().getName())
                        .inContainer(container)
                        .tailingLines(50)
                        .getLog())
                .collect(Collectors.joining("\n"));
    }

    private String brokerFilterTail() {
        try {
            return kube.client()
                    .apps()
                    .deployments()
                    .inNamespace("knative-eventing")
                    .withName("mt-broker-filter")
                    .tailingLines(20)
                    .getLog();
        } catch (RuntimeException e) {
            return "(unavailable: " + e.getMessage() + ")";
        }
    }

    private void kubectlApply(String file) {
        String path = Settings.current().repoRoot().resolve(file).toString();
        Commands.Result r = commands.run(List.of("kubectl", "-n", NS, "apply", "-f", path), Duration.ofSeconds(60));
        if (r.exit() != 0) {
            throw new IllegalStateException("kubectl apply -f " + file + " failed: " + r.out());
        }
    }

    private static double seconds(Timer.Timed<?> t) {
        return t.duration().toNanos() / 1e9;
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
