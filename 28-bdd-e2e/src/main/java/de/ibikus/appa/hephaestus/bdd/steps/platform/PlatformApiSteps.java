package de.ibikus.appa.hephaestus.bdd.steps.platform;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.bdd.ScenarioContext;
import de.ibikus.appa.hephaestus.bdd.Settings;
import de.ibikus.appa.hephaestus.bdd.steps.compose.Commands;
import de.ibikus.appa.hephaestus.bdd.steps.wait.Waits;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * 25: the platform APIs of Crossplane (App, Database) on kind, driven with kubectl. Manifests go through stdin and
 * patches are re-applied manifests: no JSON on the command line (see Commands). An App made here is deleted after
 * the scenario.
 */
public class PlatformApiSteps {

    static final String NS = "hephaestus-25";
    static final String APP = "apps.platform.hephaestus.ibikus.de";
    private static final String INGRESS = System.getProperty("bdd.ingress", "http://127.0.0.1");

    private final ScenarioContext context;
    private final Commands commands;

    public PlatformApiSteps(ScenarioContext context, Commands commands) {
        this.context = context;
        this.commands = commands;
    }

    @Then("the platform API {string} is established within {int} seconds")
    public void established(String xrd, int seconds) {
        Waits.until(
                "XRD " + xrd + " Established",
                Duration.ofSeconds(seconds),
                () -> kubectl(
                        false,
                        "get",
                        "xrd",
                        xrd,
                        "-o",
                        "jsonpath={.status.conditions[?(@.type==\"Established\")].status}"),
                out -> out.contains("True"));
    }

    @Then("the App {string} is Ready within {int} seconds")
    public void appReady(String app, int seconds) {
        Waits.until(
                "App " + app + " exists",
                Duration.ofSeconds(600),
                () -> kubectl(false, "-n", NS, "get", APP, app, "-o", "name"),
                out -> out.contains(app));
        String out = kubectl(
                false, "-n", NS, "wait", "--for=condition=Ready", APP + "/" + app, "--timeout=" + seconds + "s");
        assertThat(out).as("App %s Ready; conditions: %s", app, conditions(app)).contains("condition met");
    }

    @Then("the catalog answers through the ingress at {string}")
    public void catalogAnswers(String host) {
        Waits.until(
                "GET http://" + host + "/api/categories",
                Duration.ofSeconds(60),
                () -> RestAssured.given()
                        .header("Host", host)
                        .get(INGRESS + "/api/categories")
                        .statusCode(),
                code -> code == 200);
    }

    @When("an App {string} with {int} replica(s) and a small database is created")
    public void createApp(String app, int replicas) {
        context.onCleanup(() -> kubectl(false, "-n", NS, "delete", APP, app, "--ignore-not-found", "--wait=false"));
        applyApp(app, replicas);
    }

    @When("the App {string} is scaled to {int} replicas by its spec")
    public void scale(String app, int replicas) {
        applyApp(app, replicas);
    }

    @Then("the Deployment {string} has {int} available replicas within {int} seconds")
    public void available(String deployment, int replicas, int seconds) {
        Waits.until(
                "Deployment " + deployment + " with " + replicas + " available",
                Duration.ofSeconds(seconds),
                () -> kubectl(
                                false,
                                "-n",
                                NS,
                                "get",
                                "deployment",
                                deployment,
                                "-o",
                                "jsonpath={.status.availableReplicas}")
                        .strip(),
                out -> out.equals(Integer.toString(replicas)));
    }

    @When("the Deployment {string} is deleted by hand")
    public void deleteDeployment(String deployment) {
        kubectl(true, "-n", NS, "delete", "deployment", deployment, "--wait=true");
    }

    @Then("the Database manifest {string} is rejected with {string}")
    public void rejected(String file, String message) {
        String path = Settings.current()
                .repoRoot()
                .resolve("25-crossplane")
                .resolve(file)
                .toString();
        Commands.Result r = commands.run(
                List.of("kubectl", "-n", NS, "apply", "--dry-run=server", "-f", path), Duration.ofSeconds(60));
        assertThat(r.exit()).as("%s must be rejected: %s", file, r.out()).isNotZero();
        assertThat(r.out()).as("rejection of %s", file).contains(message);
    }

    @When("the App {string} is deleted")
    public void deleteApp(String app) {
        kubectl(true, "-n", NS, "delete", APP, app, "--wait=false");
    }

    @Then("its Deployment, pods and database {string} are gone within {int} seconds")
    public void gone(String app, int seconds) {
        Waits.until(
                "everything App " + app + " composed is gone",
                Duration.ofSeconds(seconds),
                () -> kubectl(false, "-n", NS, "get", "cluster.postgresql.cnpg.io,deployment,pod", "-o", "name")
                        .lines()
                        .filter(l -> l.contains(app))
                        .toList(),
                List::isEmpty);
    }

    private void applyApp(String app, int replicas) {
        String image = kubectl(true, "-n", NS, "get", APP, "catalog", "-o", "jsonpath={.spec.image}")
                .strip();
        String manifest = """
                apiVersion: platform.hephaestus.ibikus.de/v1alpha1
                kind: App
                metadata:
                  name: %s
                spec:
                  image: %s
                  replicas: %d
                  host: e2e.crossplane.localtest.me
                  database:
                    size: small
                """.formatted(app, image, replicas);
        Commands.Result r =
                commands.run(List.of("kubectl", "-n", NS, "apply", "-f", "-"), Duration.ofSeconds(60), manifest);
        assertThat(r.exit()).as("apply App %s: %s", app, r.out()).isZero();
    }

    private String conditions(String app) {
        return kubectl(
                false,
                "-n",
                NS,
                "get",
                APP,
                app,
                "-o",
                "jsonpath={range .status.conditions[*]}{.type}={.status} ({.reason}: {.message}){\"\\n\"}{end}");
    }

    private String kubectl(boolean mustSucceed, String... args) {
        List<String> argv = new ArrayList<>(List.of("kubectl"));
        argv.addAll(List.of(args));
        Commands.Result r = commands.run(argv, Duration.ofMinutes(16));
        if (mustSucceed) {
            assertThat(r.exit()).as("%s: %s", String.join(" ", argv), r.out()).isZero();
        }
        return r.out();
    }
}
