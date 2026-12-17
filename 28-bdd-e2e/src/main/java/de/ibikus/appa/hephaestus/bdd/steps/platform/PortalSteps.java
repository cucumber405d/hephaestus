package de.ibikus.appa.hephaestus.bdd.steps.platform;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.bdd.Settings;
import de.ibikus.appa.hephaestus.bdd.steps.wait.Waits;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import io.restassured.config.HttpClientConfig;
import io.restassured.config.RestAssuredConfig;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.snakeyaml.engine.v2.api.Load;
import org.snakeyaml.engine.v2.api.LoadSettings;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * 27: the Backstage portal on kind, through the platform Gateway with its host name — the catalog lists every
 * subproject, TechDocs build, the template new-app runs as a dry run (publish not executed), and the Kubernetes plugin
 * sees pods. Calls carry a guest token.
 */
public class PortalSteps {

    private static final String INGRESS = System.getProperty("bdd.ingress", "http://127.0.0.1");
    private static final String HOST = System.getProperty("bdd.host.portal", "backstage.localtest.me");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final Path root = Settings.current().repoRoot();
    private String token;
    private Map<String, String> dryRunFiles = Map.of();
    private Map<String, Object> values;

    @Given("the portal answers its healthcheck within {int} seconds")
    public void healthcheck(int seconds) {
        Waits.until(
                "the portal's /healthcheck",
                Duration.ofSeconds(seconds),
                () -> request().get(INGRESS + "/healthcheck").statusCode(),
                code -> code == 200);
    }

    @Then("the catalog lists a Component for every subproject within {int} seconds")
    public void everySubproject(int seconds) throws IOException {
        Set<String> subprojects;
        try (Stream<Path> dirs = Files.list(root)) {
            subprojects = dirs.filter(Files::isDirectory)
                    .map(p -> p.getFileName().toString())
                    .filter(n -> n.matches("\\d\\d-.*"))
                    .collect(Collectors.toSet());
        }
        Waits.until(
                "Components for " + subprojects.size() + " subprojects",
                Duration.ofSeconds(seconds),
                () -> {
                    Response r = authorized()
                            .get(INGRESS + "/api/catalog/entities?filter=kind=component&fields=metadata.name");
                    Set<String> names = r.statusCode() == 200
                            ? Set.copyOf(r.jsonPath().getList("metadata.name", String.class))
                            : Set.of();
                    return subprojects.stream()
                            .filter(s -> !names.contains(s))
                            .sorted()
                            .toList();
                },
                List::isEmpty);
    }

    @Then("the TechDocs of {string} are built and served within {int} minutes")
    public void techDocs(String component, int minutes) {
        Waits.until(
                "TechDocs of " + component,
                Duration.ofMinutes(minutes),
                () -> {
                    // the sync builds the docs before it answers: minutes, longer than the default read timeout
                    authorized()
                            .config(RestAssuredConfig.config()
                                    .httpClient(HttpClientConfig.httpClientConfig()
                                            .setParam("http.socket.timeout", 600_000)))
                            .get(INGRESS + "/api/techdocs/sync/default/component/" + component);
                    Response page = authorized()
                            .get(INGRESS + "/api/techdocs/static/docs/default/component/" + component + "/index.html");
                    return page.statusCode() + " "
                            + page.asString().toLowerCase().contains(component.substring(3));
                },
                seen -> seen.equals("200 true"));
    }

    @When("the template {string} runs as a dry run with the test values")
    public void dryRun(String template) {
        values = readJson(root.resolve("27-backstage/test/template/values.json"));
        Response r = dryRunWith(template, values);
        assertThat(r.statusCode()).as("dry run: %s", r.asString()).isEqualTo(200);
        dryRunFiles = new LinkedHashMap<>();
        for (Map<String, String> f : r.jsonPath().<Map<String, String>>getList("directoryContents")) {
            dryRunFiles.put(
                    f.get("path"),
                    new String(Base64.getDecoder().decode(f.get("base64Content")), StandardCharsets.UTF_8));
        }
    }

    @Then("the dry run wrote the App equal to the fixture, its catalog Component and an impact file")
    public void dryRunFiles() {
        String name = (String) values.get("name");
        String app = dryRunFiles.keySet().stream()
                .filter(p -> p.endsWith("27-backstage/team/" + name + ".yaml"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no App file in the dry run: " + dryRunFiles.keySet()));
        assertThat(yaml(dryRunFiles.get(app)))
                .as("the App of the dry run")
                .isEqualTo(yaml(read(root.resolve("27-backstage/test/template/expected-app.yaml"))));
        assertThat(dryRunFiles.keySet())
                .as("files of the dry run")
                .anyMatch(p -> p.endsWith("27-backstage/catalog-team/" + name + ".yaml"))
                .anyMatch(p -> p.endsWith("impacts/impact_backstage_new-app-" + name + ".md"));
    }

    @Then("the template {string} refuses the name {string}")
    public void refuses(String template, String name) {
        Map<String, Object> bad = new LinkedHashMap<>(readJson(root.resolve("27-backstage/test/template/values.json")));
        bad.put("name", name);
        assertThat(dryRunWith(template, bad).statusCode())
                .as("dry run with the name %s", name)
                .isNotEqualTo(200);
    }

    @Then("the Kubernetes plugin sees at least {int} pod(s) of the Component {string} labelled {string}")
    public void kubernetesPods(int atLeast, String component, String selector) {
        Map<String, Object> entity = Map.of(
                "apiVersion", "backstage.io/v1alpha1",
                "kind", "Component",
                "metadata",
                        Map.of(
                                "name",
                                component,
                                "annotations",
                                Map.of("backstage.io/kubernetes-label-selector", selector)));
        Response r = authorized()
                .contentType(ContentType.JSON)
                .body(Map.of("entity", entity))
                .post(INGRESS + "/api/kubernetes/services/" + component);
        assertThat(r.statusCode()).as("Kubernetes plugin: %s", r.asString()).isEqualTo(200);
        JsonNode items = JSON.readTree(r.asString()).path("items");
        int pods = 0;
        for (JsonNode cluster : items) {
            for (JsonNode resource : cluster.path("resources")) {
                if ("pods".equals(resource.path("type").asString())) {
                    pods += resource.path("resources").size();
                }
            }
        }
        assertThat(pods)
                .as("pods of %s seen by the Kubernetes plugin", component)
                .isGreaterThanOrEqualTo(atLeast);
    }

    private Response dryRunWith(String template, Map<String, Object> templateValues) {
        Path dir = root.resolve("27-backstage/templates").resolve(template);
        Object templateJson = yaml(read(dir.resolve("template.yaml")));
        List<Map<String, String>> files;
        try (Stream<Path> walk = Files.walk(dir.resolve("skeleton"))) {
            files = walk.filter(Files::isRegularFile)
                    .sorted()
                    .map(p -> Map.of(
                            "path", dir.relativize(p).toString().replace('\\', '/'),
                            "base64Content", Base64.getEncoder().encodeToString(bytes(p))))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("template", templateJson);
        body.put("values", templateValues);
        body.put("secrets", Map.of());
        body.put("directoryContents", files);
        return authorized()
                .contentType(ContentType.JSON)
                .body(JSON.writeValueAsString(body))
                .post(INGRESS + "/api/scaffolder/v2/dry-run");
    }

    private RequestSpecification request() {
        return RestAssured.given().header("Host", HOST);
    }

    private RequestSpecification authorized() {
        if (token == null) {
            // An explicit JSON body: without one, REST Assured sends a POST as form data in ISO-8859-1, which the
            // portal's body parser may refuse (e2e.py sends no Content-Type at all)
            Response r = request().contentType(ContentType.JSON).body("{}").post(INGRESS + "/api/auth/guest/refresh");
            String body = r.asString();
            assertThat(r.statusCode())
                    .as("guest token from the portal: %s", body)
                    .isEqualTo(200);
            token = r.jsonPath().getString("backstageIdentity.token");
            assertThat(token).as("guest token in: %s", body).isNotBlank();
        }
        return request().header("Authorization", "Bearer " + token);
    }

    /** Plain maps and lists, so two documents compare by content (like the dicts of e2e.py). */
    private static Object yaml(String text) {
        return new Load(LoadSettings.builder().build()).loadFromString(text);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> readJson(Path path) {
        return JSON.readValue(read(path), Map.class);
    }

    private static String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] bytes(Path path) {
        try {
            return Files.readAllBytes(path);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
