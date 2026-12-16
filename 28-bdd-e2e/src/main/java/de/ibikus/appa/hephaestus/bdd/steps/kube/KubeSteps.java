package de.ibikus.appa.hephaestus.bdd.steps.kube;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.bdd.ScenarioContext;
import de.ibikus.appa.hephaestus.bdd.Settings;
import de.ibikus.appa.hephaestus.bdd.steps.wait.LogWait;
import de.ibikus.appa.hephaestus.bdd.steps.wait.Waits;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.fabric8.kubernetes.api.model.Pod;
import io.fabric8.kubernetes.api.model.PodBuilder;
import io.fabric8.kubernetes.api.model.apps.Deployment;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Technique: Deployments, pods and logs of the subproject's namespace, and a curl pod outside the mesh. */
public class KubeSteps {

    static final String CURL_IMAGE = "curlimages/curl:8.11.1";

    private final ScenarioContext context;
    private final Kube kube;
    private final String namespace;
    private String podAnswer;

    public KubeSteps(ScenarioContext context, Kube kube) {
        this(context, kube, Settings.current().namespace());
    }

    KubeSteps(ScenarioContext context, Kube kube, String namespace) {
        this.context = context;
        this.kube = kube;
        this.namespace = namespace;
    }

    @Given("the deployment {string} has {int} ready pods")
    public void deploymentReady(String name, int pods) {
        Waits.until(
                "deployment " + name + " has " + pods + " ready pods",
                Duration.ofSeconds(300),
                () -> {
                    Deployment d = kube.client()
                            .apps()
                            .deployments()
                            .inNamespace(namespace)
                            .withName(name)
                            .get();
                    return d == null || d.getStatus() == null
                            ? null
                            : d.getStatus().getReadyReplicas();
                },
                ready -> ready != null && ready >= pods);
    }

    @Then("the pods labelled {string} have label {string}")
    public void podsHaveLabel(String selector, String label) {
        String[] kv = label.split("=", 2);
        List<Pod> pods = pods(selector);
        assertThat(pods).as("pods labelled %s in %s", selector, namespace).isNotEmpty();
        String without = pods.stream()
                .filter(p -> !kv[1].equals(p.getMetadata().getLabels().get(kv[0])))
                .map(p -> p.getMetadata().getName())
                .collect(Collectors.joining(", "));
        assertThat(without).as("pods without %s", label).isEmpty();
    }

    /**
     * A one-shot curl pod that is not part of the mesh ({@code istio.io/dataplane-mode=none}); its log is the HTTP
     * status, {@code 000} when the connection was reset or refused. The pod is deleted after the scenario.
     */
    @When("a pod {string} outside the mesh calls {string}")
    public void outsidePodCalls(String name, String url) {
        startOutsidePod(name, url);
        Waits.until(
                "pod " + name + " finished",
                Duration.ofSeconds(120),
                () -> phase(name),
                phase -> "Succeeded".equals(phase) || "Failed".equals(phase));
        podAnswer = kube.client()
                .pods()
                .inNamespace(namespace)
                .withName(name)
                .getLog()
                .strip();
    }

    @Then("the pod's answer is {string}")
    public void podAnswerIs(String expected) {
        assertThat(podAnswer).as("HTTP status logged by the curl pod").isEqualTo(expected);
    }

    @Then("the pod logs of {string} contain {string} within {int} seconds")
    public void podLogsContain(String selector, String text, int seconds) {
        LogWait.until("logs of " + selector, Duration.ofSeconds(seconds), () -> logs(selector), text);
    }

    void startOutsidePod(String name, String url) {
        Pod pod = new PodBuilder()
                .withNewMetadata()
                .withName(name)
                .withNamespace(namespace)
                .withLabels(Map.of("istio.io/dataplane-mode", "none", "app.kubernetes.io/part-of", "bdd-e2e"))
                .endMetadata()
                .withNewSpec()
                .withRestartPolicy("Never")
                .addNewContainer()
                .withName("curl")
                .withImage(CURL_IMAGE)
                .withArgs("-s", "-o", "/dev/null", "-w", "%{http_code}", "-m", "10", url)
                .endContainer()
                .endSpec()
                .build();
        context.onCleanup(
                () -> kube.client().pods().inNamespace(namespace).withName(name).delete());
        kube.client().pods().inNamespace(namespace).resource(pod).create();
    }

    private String phase(String name) {
        Pod pod = kube.client().pods().inNamespace(namespace).withName(name).get();
        return pod == null || pod.getStatus() == null ? null : pod.getStatus().getPhase();
    }

    private List<Pod> pods(String selector) {
        Map<String, String> labels = Map.of(selector.split("=", 2)[0].strip(), selector.split("=", 2)[1].strip());
        return kube.client()
                .pods()
                .inNamespace(namespace)
                .withLabels(labels)
                .list()
                .getItems();
    }

    /** The logs of every matching pod, from its first container (the application; sidecars come after it). */
    private String logs(String selector) {
        return pods(selector).stream()
                .map(p -> kube.client()
                        .pods()
                        .inNamespace(namespace)
                        .withName(p.getMetadata().getName())
                        .inContainer(p.getSpec().getContainers().getFirst().getName())
                        .getLog())
                .collect(Collectors.joining("\n"));
    }
}
