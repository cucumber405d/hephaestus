package de.ibikus.appa.hephaestus.bdd.steps.platform;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.bdd.ScenarioContext;
import de.ibikus.appa.hephaestus.bdd.Settings;
import de.ibikus.appa.hephaestus.bdd.steps.compose.Commands;
import de.ibikus.appa.hephaestus.bdd.steps.kube.Kube;
import de.ibikus.appa.hephaestus.bdd.steps.wait.Waits;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.fabric8.kubernetes.api.model.GenericKubernetesResource;
import io.fabric8.kubernetes.api.model.NamespaceBuilder;
import io.fabric8.kubernetes.api.model.Pod;
import io.fabric8.kubernetes.api.model.PodBuilder;
import io.fabric8.kubernetes.client.dsl.base.ResourceDefinitionContext;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The 19 mesh (Istio ambient) from inside the cluster. Probe pods run curl under the service accounts the
 * authorization policies name (gateway, ordering, drill) and one in a namespace outside the mesh; the identity of the
 * caller is the point of every check. Weights and retries go through the project's own {@code scripts/route.sh}.
 */
public class MeshSteps {

    static final String NS = "hephaestus-19";
    static final String OUTSIDE_NS = "hephaestus-19-outside";
    static final String CURL_IMAGE = "curlimages/curl:8.17.0";
    private static final Duration CALL = Duration.ofSeconds(30);

    private final ScenarioContext context;
    private final Kube kube;
    private final Commands commands;
    private String probeAnswer;
    private Map<String, Integer> answers = Map.of();
    private long receivedBefore;
    private long retriesBefore;
    private long received;
    private long retries;

    public MeshSteps(ScenarioContext context, Kube kube, Commands commands) {
        this.context = context;
        this.kube = kube;
        this.commands = commands;
    }

    @Given("the probes run as gateway, ordering and drill, and one outside the mesh")
    public void probes() {
        if (kube.client().namespaces().withName(OUTSIDE_NS).get() == null) {
            kube.client()
                    .namespaces()
                    .resource(new NamespaceBuilder()
                            .withNewMetadata()
                            .withName(OUTSIDE_NS)
                            .endMetadata()
                            .build())
                    .create();
        }
        for (String sa : List.of("gateway", "ordering", "drill")) {
            probe(NS, sa);
        }
        probe(OUTSIDE_NS, "default");
    }

    @Then("every pod of gateway, ordering and inventory is in the mesh")
    public void everyPodInMesh() {
        List<Pod> pods = kube.client()
                .pods()
                .inNamespace(NS)
                .withLabelIn("app.kubernetes.io/name", "gateway", "ordering", "inventory")
                .list()
                .getItems();
        assertThat(pods).as("pods of 19").isNotEmpty();
        String uncaptured = pods.stream()
                .filter(p -> !"enabled".equals(p.getMetadata().getAnnotations().get("ambient.istio.io/redirection")))
                .map(p -> p.getMetadata().getName())
                .collect(Collectors.joining(", "));
        assertThat(uncaptured).as("pods not captured by ztunnel").isEmpty();
    }

    /** {@code {inventory-v1}} in the URL stands for the IP of a running Inventory v1 pod. */
    @When("the {word} probe calls {string}")
    public void probeCalls(String probe, String url) {
        probeAnswer = curl(probe, "", url);
    }

    @When("the {word} probe calls {string} with header {string}")
    public void probeCallsWithHeader(String probe, String url, String header) {
        probeAnswer = curl(probe, "-H " + quote(header), url);
    }

    @When("the {word} probe posts {string} to {string}")
    public void probePosts(String probe, String body, String url) {
        probeAnswer = curl(probe, "-X POST -H 'Content-Type: application/json' -d " + quote(body), url);
    }

    @Then("the probe gets {int}")
    public void probeGets(int status) {
        assertThat(probeAnswer).as("HTTP status seen by the probe").isEqualTo(Integer.toString(status));
    }

    @Then("the probe's connection is refused")
    public void probeRefused() {
        assertThat(probeAnswer)
                .as("curl status (000 = connection reset or refused)")
                .isEqualTo("000");
    }

    @When("the inventory route sends {int} % to v1 and {int} % to v2")
    public void route(int v1, int v2) {
        routeScript(Integer.toString(v1), Integer.toString(v2), "plain");
    }

    @Then("{int} of {int} stock calls from the gateway reach {word}")
    public void stockCallsReach(int expected, int calls, String version) {
        String script = "for i in $(seq 1 %d); do curl -s -D - -o /dev/null -H 'API-Version: 2' ".formatted(calls)
                + "http://inventory/api/stock/ANVIL-01 | tr -d '\\r' | sed -n 's/^[Xx]-[Ii]nventory-[Vv]ersion: //p';"
                + " done";
        Waits.until(
                expected + " of " + calls + " stock calls reach " + version,
                Duration.ofSeconds(30),
                () -> count(kube.exec(NS, "probe-gateway", null, script, Duration.ofSeconds(120))),
                seen -> seen.equals(Map.of(version, expected)));
    }

    @When("the inventory route is resilient")
    public void resilient() {
        routeScript("100", "0", "resilient");
    }

    @Then("the inventory route retries {int} times")
    public void routeRetries(int attempts) {
        GenericKubernetesResource route = kube.client()
                .genericKubernetesResources(new ResourceDefinitionContext.Builder()
                        .withGroup("gateway.networking.k8s.io")
                        .withVersion("v1")
                        .withPlural("httproutes")
                        .withNamespaced(true)
                        .build())
                .inNamespace(NS)
                .withName("inventory")
                .get();
        Object value = route == null ? null : route.get("spec", "rules", 0, "retry", "attempts");
        assertThat(value)
                .as("GATE: HTTPRoute.spec.rules[].retry was dropped by the API server: the Gateway API CRDs lack the"
                        + " experimental retry field")
                .isEqualTo(attempts);
    }

    @Given("every Inventory v1 pod fails {int} % of requests")
    public void inventoryFails(int percent) {
        context.onCleanup(this::faultsOffAll);
        for (String ip : inventoryIps("v1")) {
            String code = curl(
                    "drill",
                    "-X POST -H 'Content-Type: application/json' -d "
                            + quote("{\"errorRate\":%s,\"delayMs\":0}".formatted(percent / 100.0)),
                    "http://" + ip + ":8081/actuator/faults");
            assertThat(code).as("faults on %s", ip).isEqualTo("200");
        }
    }

    @When("ordering sends {int} reservations to Inventory")
    public void reservations(int count) {
        receivedBefore = receivedTotal();
        retriesBefore = waypointRetries();
        String script = ("for i in $(seq 1 %d); do id=$(cat /proc/sys/kernel/random/uuid); curl -s -o /dev/null"
                        + " -w '%%{http_code}\\n' -X POST -H 'Content-Type: application/json' -H 'API-Version: 2'"
                        + " -d \"{\\\"orderId\\\":\\\"$id\\\",\\\"lines\\\":[{\\\"sku\\\":\\\"BULK-01\\\",\\\"quantity\\\":1}]}\""
                        + " http://inventory/api/reservations; done")
                .formatted(count);
        answers = count(kube.exec(NS, "probe-ordering", null, script, Duration.ofSeconds(300)));
        received = receivedTotal() - receivedBefore;
        retries = waypointRetries() - retriesBefore;
    }

    @Then("fewer than {int} reservations failed")
    public void fewerFailed(int limit) {
        int failed = answers.entrySet().stream()
                .filter(e -> !Set.of("200", "201").contains(e.getKey()))
                .mapToInt(Map.Entry::getValue)
                .sum();
        assertThat(failed).as("failed reservations; answers %s", answers).isLessThan(limit);
    }

    @Then("at least {int} attempts reached Inventory")
    public void attemptsReached(int atLeast) {
        assertThat(received)
                .as("GATE: requests that reached Inventory (the waypoint must retry); answers %s", answers)
                .isGreaterThanOrEqualTo(atLeast);
    }

    @Then("the waypoint counted retries")
    public void waypointCounted() {
        assertThat(retries)
                .as("the waypoint's retry counter (proxyStatsMatcher on the waypoint?)")
                .isPositive();
    }

    private void probe(String namespace, String sa) {
        String name = "probe-" + sa;
        if (kube.client().pods().inNamespace(namespace).withName(name).get() == null) {
            kube.client()
                    .pods()
                    .inNamespace(namespace)
                    .resource(new PodBuilder()
                            .withNewMetadata()
                            .withName(name)
                            .withNamespace(namespace)
                            .endMetadata()
                            .withNewSpec()
                            .withServiceAccountName(sa)
                            .withRestartPolicy("Never")
                            .addNewContainer()
                            .withName(name)
                            .withImage(CURL_IMAGE)
                            .withCommand("sleep", "86400")
                            .endContainer()
                            .endSpec()
                            .build())
                    .create();
        }
        Waits.until(
                "probe " + name + " ready in " + namespace,
                Duration.ofSeconds(120),
                () -> {
                    Pod pod = kube.client()
                            .pods()
                            .inNamespace(namespace)
                            .withName(name)
                            .get();
                    return pod.getStatus().getConditions().stream()
                            .anyMatch(c -> "Ready".equals(c.getType()) && "True".equals(c.getStatus()));
                },
                ready -> ready);
    }

    private String curl(String probe, String args, String url) {
        String target = url.contains("{inventory-v1}") ? url.replace("{inventory-v1}", firstV1()) : url;
        String namespace = "outside".equals(probe) ? OUTSIDE_NS : NS;
        String pod = "outside".equals(probe) ? "probe-default" : "probe-" + probe;
        String command = "curl -s -o /dev/null -w '%{http_code}' -m 5 " + args + " " + quote(target) + " || true";
        return kube.exec(namespace, pod, null, command, CALL).strip();
    }

    private String firstV1() {
        List<String> ips = inventoryIps("v1");
        assertThat(ips).as("running Inventory v1 pods").isNotEmpty();
        return ips.getFirst();
    }

    private List<String> inventoryIps(String version) {
        var labels = new TreeMap<String, String>();
        labels.put("app.kubernetes.io/name", "inventory");
        if (version != null) {
            labels.put("version", version);
        }
        return kube.client().pods().inNamespace(NS).withLabels(labels).list().getItems().stream()
                .filter(p -> "Running".equals(p.getStatus().getPhase())
                        && p.getMetadata().getDeletionTimestamp() == null)
                .map(p -> p.getStatus().getPodIP())
                .toList();
    }

    private long receivedTotal() {
        long sum = 0;
        for (String ip : inventoryIps(null)) {
            String metrics =
                    kube.exec(NS, "probe-drill", null, "curl -s http://" + ip + ":8081/actuator/prometheus", CALL);
            sum += metrics.lines()
                    .filter(l -> l.startsWith("inventory_reservations_received_total"))
                    .mapToDouble(l -> Double.parseDouble(l.substring(l.lastIndexOf(' ') + 1)))
                    .sum();
        }
        return sum;
    }

    private long waypointRetries() {
        Pod waypoint = kube.client()
                .pods()
                .inNamespace(NS)
                .withLabel("gateway.networking.k8s.io/gateway-name", "waypoint")
                .list()
                .getItems()
                .getFirst();
        // the proxy image is distroless: no shell, so the program is run directly
        String stats = kube.execArgv(
                NS, waypoint.getMetadata().getName(), null, CALL, "pilot-agent", "request", "GET", "stats");
        return stats.lines()
                .filter(l -> l.contains("inventory"))
                .map(l -> l.split(": ", 2))
                .filter(kv -> kv.length == 2 && kv[0].matches(".*upstream_rq_retry$"))
                .mapToLong(kv -> Long.parseLong(kv[1].strip()))
                .sum();
    }

    private void faultsOffAll() {
        for (String ip : inventoryIps(null)) {
            curl("drill", "-X DELETE", "http://" + ip + ":8081/actuator/faults");
        }
    }

    private void routeScript(String v1, String v2, String mode) {
        context.onCleanup(() -> runRoute("100", "0", "plain"));
        runRoute(v1, v2, mode);
    }

    private void runRoute(String v1, String v2, String mode) {
        String script = Settings.current()
                .repoRoot()
                .resolve("19-service-mesh/scripts/route.sh")
                .toString()
                .replace('\\', '/');
        Commands.Result result = commands.run(List.of(Commands.bash(), script, v1, v2, mode), Duration.ofSeconds(60));
        if (result.exit() != 0) {
            throw new IllegalStateException("route.sh " + v1 + " " + v2 + " " + mode + " failed: " + result.out());
        }
    }

    /** "200\n200\n503\n" -> {200=2, 503=1}; blank lines ignored. */
    static Map<String, Integer> count(String lines) {
        Map<String, Integer> counts = new TreeMap<>();
        Matcher m = Pattern.compile("(?m)^\\s*(\\S+)\\s*$").matcher(lines);
        while (m.find()) {
            counts.merge(m.group(1), 1, Integer::sum);
        }
        return counts;
    }

    private static String quote(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }
}
