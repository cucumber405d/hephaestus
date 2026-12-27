package de.ibikus.appa.hephaestus.security.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;
import org.yaml.snakeyaml.Yaml;

/**
 * The realm files against a real Keycloak (the other gateway tests use a stub): the realm is imported, the demo users
 * can log in, weak passwords are refused and guessing locks the account.
 */
class KeycloakRealmIT {

    private static final String REALM_FILE = "../keycloak/hephaestus-realm.json";
    private static final String WRONG = "this-is-not-the-password";

    /** Same image as compose.yaml. */
    private static final GenericContainer<?> KEYCLOAK = new GenericContainer<>(image())
            .withCommand("start-dev", "--import-realm")
            .withEnv("KC_BOOTSTRAP_ADMIN_USERNAME", "admin")
            .withEnv("KC_BOOTSTRAP_ADMIN_PASSWORD", "admin")
            .withCopyFileToContainer(MountableFile.forHostPath(REALM_FILE), "/opt/keycloak/data/import/realm.json")
            .withCreateContainerCmdModifier(command -> command.getHostConfig().withMemory(1024L * 1024 * 1024))
            .withExposedPorts(8080)
            .waitingFor(Wait.forHttp("/realms/hephaestus").withStartupTimeout(Duration.ofMinutes(4)));

    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @BeforeAll
    static void start() {
        KEYCLOAK.start();
    }

    @AfterAll
    static void stop() {
        KEYCLOAK.stop();
    }

    @ParameterizedTest
    @ValueSource(strings = {"alice", "bob", "admin"})
    void theDemoUsersLogInThroughTheForm(String user) {
        var browser = new Browser();
        var page = browser.navigate(uri("/realms/hephaestus/protocol/openid-connect/auth?"
                + form(Map.of(
                        "client_id", "shop-gateway",
                        "response_type", "code",
                        "scope", "openid",
                        "redirect_uri", "http://localhost:8080/login/oauth2/code/keycloak",
                        "code_challenge", "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
                        "code_challenge_method", "S256"))));
        var action = Pattern.compile("action=\"([^\"]+)\"").matcher(page.body());
        assertThat(action.find()).as("a login form").isTrue();

        var answer = browser.submit(
                URI.create(action.group(1).replace("&amp;", "&")),
                form(Map.of("username", user, "password", passwordOf(user), "credentialId", "")));

        assertThat(answer.headers().firstValue("Location"))
                .hasValueSatisfying(location -> assertThat(location)
                        .startsWith("http://localhost:8080/login/oauth2/code/keycloak?")
                        .contains("code="));
    }

    /** V6.3.1: after five wrong passwords even the right one is refused, until the lock runs out or is lifted. */
    @Test
    void guessingLocksTheUser() throws Exception {
        guess("bob", 4);
        assertThat(token("bob", passwordOf("bob")).statusCode())
                .as("a user may mistype four times")
                .isEqualTo(200);

        guess("bob", 5);

        assertThat(token("bob", passwordOf("bob")).statusCode())
                .as("the right password of a locked user")
                .isEqualTo(400);
        assertThat(token("alice", passwordOf("alice")).statusCode())
                .as("other users are not affected")
                .isEqualTo(200);

        liftAllLocks();
        assertThat(token("bob", passwordOf("bob")).statusCode())
                .as("the lock was the reason")
                .isEqualTo(200);
    }

    /** A script is faster than a person: two wrong passwords within a second are enough. */
    @Test
    void fastGuessingLocksTheUserAtOnce() throws Exception {
        token("admin", WRONG);
        token("admin", WRONG);

        assertThat(token("admin", passwordOf("admin")).statusCode()).isEqualTo(400);

        liftAllLocks();
        assertThat(token("admin", passwordOf("admin")).statusCode()).isEqualTo(200);
    }

    private static void liftAllLocks() throws Exception {
        var lifted = send(admin("/admin/realms/hephaestus/attack-detection/brute-force/users")
                .DELETE());
        assertThat(lifted.statusCode()).isEqualTo(204);
    }

    /** V6.2.1 and V6.2.5: length counts, digits and signs do not. The user name does not make a password either. */
    @Test
    void aShortPasswordIsRefused() throws Exception {
        var created = send(admin("/admin/realms/hephaestus/users")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"username\":\"a-very-long-user-name\",\"enabled\":true}")));
        assertThat(created.statusCode()).isEqualTo(201);
        var user = URI.create(created.headers().firstValue("Location").orElseThrow())
                .getPath();

        assertThat(setPassword(user, "fourteen-chars")).isEqualTo(400);
        assertThat(setPassword(user, "a-very-long-user-name")).isEqualTo(400);
        assertThat(setPassword(user, "onlyfifteenchar")).isEqualTo(204);
    }

    /** Compose and the cluster import the same realm from two files. */
    @Test
    void theClusterImportsTheSameRealm() throws Exception {
        Map<String, Object> cluster = new Yaml().load(Files.readString(Path.of("../k8s/keycloak-realm.yaml")));
        Object compose = new Yaml().load(Files.readString(Path.of(REALM_FILE)));

        assertThat(((Map<?, ?>) cluster.get("spec")).get("realm")).isEqualTo(compose);
    }

    /** Slower than one try a second: faster guessing is locked by another rule of Keycloak (quick login check). */
    private static void guess(String user, int times) throws Exception {
        for (int i = 0; i < times; i++) {
            Thread.sleep(1_100);
            assertThat(token(user, WRONG).body()).contains("invalid_grant");
        }
    }

    /** From the realm file: the demo passwords are written down there and in docs/start.md only. */
    private static String passwordOf(String user) {
        var realm = (Map<?, ?>) load(REALM_FILE);
        for (var each : (Iterable<?>) realm.get("users")) {
            var candidate = (Map<?, ?>) each;
            if (user.equals(candidate.get("username"))) {
                var credentials = (java.util.List<?>) candidate.get("credentials");
                return (String) ((Map<?, ?>) credentials.getFirst()).get("value");
            }
        }
        throw new IllegalArgumentException(user);
    }

    private static String image() {
        var services = (Map<?, ?>) ((Map<?, ?>) load("../compose.yaml")).get("services");
        return (String) ((Map<?, ?>) services.get("keycloak")).get("image");
    }

    private static Object load(String file) {
        try {
            return new Yaml().load(Files.readString(Path.of(file)));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static HttpResponse<String> token(String user, String password) throws Exception {
        return send(HttpRequest.newBuilder(uri("/realms/hephaestus/protocol/openid-connect/token"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form(Map.of(
                        "grant_type", "password", "client_id", "shop-cli", "username", user, "password", password)))));
    }

    private static int setPassword(String userPath, String password) throws Exception {
        return send(admin(userPath + "/reset-password")
                        .header("Content-Type", "application/json")
                        .PUT(HttpRequest.BodyPublishers.ofString(
                                "{\"type\":\"password\",\"temporary\":false,\"value\":\"" + password + "\"}")))
                .statusCode();
    }

    /** A request to the Admin API with a fresh token (it lives one minute). */
    private static HttpRequest.Builder admin(String path) throws Exception {
        var answer = send(HttpRequest.newBuilder(uri("/realms/master/protocol/openid-connect/token"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form(Map.of(
                        "grant_type",
                        "password",
                        "client_id",
                        "admin-cli",
                        "username",
                        "admin",
                        "password",
                        "admin")))));
        Map<String, Object> json = new Yaml().load(answer.body());
        return HttpRequest.newBuilder(uri(path)).header("Authorization", "Bearer " + json.get("access_token"));
    }

    private static HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static URI uri(String path) {
        return URI.create("http://localhost:" + KEYCLOAK.getMappedPort(8080) + path);
    }

    private static String form(Map<String, String> fields) {
        return fields.entrySet().stream()
                .map(field -> field.getKey() + "=" + URLEncoder.encode(field.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }
}
