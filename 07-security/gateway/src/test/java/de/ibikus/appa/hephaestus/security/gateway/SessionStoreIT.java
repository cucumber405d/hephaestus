package de.ibikus.appa.hephaestus.security.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.yaml.snakeyaml.Yaml;

/**
 * The store with the users' tokens, run and reached as in k8s/redis.yaml and k8s/gateway.yaml.
 *
 * <p>Anybody may start a login, and every start needs a session (state, nonce, PKCE verifier). So the store can be filled
 * from outside, and what happens then is a decision: here Redis gets less memory, and a flood of started logins meets a
 * user who is at work.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SessionStoreIT {

    /** Room for about 850 sessions (some 3.5 kB each): small enough to fill quickly, large enough that "least recently" means seconds. */
    private static final int HEADROOM_BYTES = 3_000_000;

    private static final int BATCHES = 60;
    private static final int LOGINS_PER_BATCH = 50;

    static final StubBackend ORDERING = new StubBackend("ordering");
    static final StubKeycloak KEYCLOAK = new StubKeycloak();
    private static final String PASSWORD = "a-password-for-this-test";

    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:8-alpine")
            .withExposedPorts(6379)
            .withCommand(concat(List.of("redis-server"), kubernetesArguments()).stream()
                    .map(SessionStoreIT::withPassword)
                    .toArray(String[]::new));

    @DynamicPropertySource
    static void wiring(DynamicPropertyRegistry registry) {
        REDIS.start();
        registry.add("ORDERING_URL", ORDERING::url);
        registry.add("OAUTH2_ISSUER", KEYCLOAK::issuer);
        registry.add("OAUTH2_AUTHORIZATION_URI", () -> KEYCLOAK.url() + "/auth");
        registry.add("OAUTH2_TOKEN_URI", () -> KEYCLOAK.url() + "/token");
        registry.add("OAUTH2_JWK_SET_URI", () -> KEYCLOAK.url() + "/certs");
        registry.add("SHOP_GATEWAY_CLIENT_SECRET", () -> "test-secret");
        registry.add(
                "REDIS_URL",
                () -> withPassword((String) environment(container("../k8s/gateway.yaml"), "REDIS_URL")
                                .get("value"))
                        .replace("@redis:6379", "@" + REDIS.getHost() + ":" + REDIS.getMappedPort(6379)));
    }

    @AfterAll
    static void stop() {
        ORDERING.close();
        KEYCLOAK.close();
        REDIS.stop();
    }

    @Value("${local.server.port}")
    int port;

    /** A NetworkPolicy keeps other pods away; if it does not work, the sessions and the tokens are still not open. */
    @Test
    void redisAnswersOnlyWithThePassword() throws Exception {
        assertThat(REDIS.execInContainer("redis-cli", "DBSIZE").getStdout()).contains("NOAUTH");
        assertThat(login().get(uri("/api/orders/42")).statusCode())
                .as("the gateway knows the password")
                .isEqualTo(200);
        assertThat(environment(container("../k8s/redis.yaml"), "REDIS_PASSWORD").get("valueFrom"))
                .as("both pods read the same Secret")
                .isNotNull()
                .isEqualTo(environment(container("../k8s/gateway.yaml"), "REDIS_PASSWORD")
                        .get("valueFrom"));
    }

    @Test
    void redisStopsGrowingBeforeTheContainerLimitInKubernetesAndCompose() {
        assertThat(megabytes(argument(kubernetesArguments(), "--maxmemory")))
                .isLessThanOrEqualTo(megabytes(kubernetesMemoryLimit()) * 3 / 4);
        for (var name : List.of("--maxmemory", "--maxmemory-policy")) {
            assertThat(argument(composeArguments(), name)).as(name).isEqualTo(argument(kubernetesArguments(), name));
        }
    }

    @Test
    void aFloodOfStartedLoginsDoesNotThrowOutAUserAtWork() throws Exception {
        redis("CONFIG", "SET", "maxmemory", Long.toString(usedMemory() + HEADROOM_BYTES));
        var alice = login();
        // No cookie jar: every request is a new visitor
        var visitors = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        var startLogin =
                HttpRequest.newBuilder(uri("/oauth2/authorization/keycloak")).build();

        for (int batch = 0; batch < BATCHES; batch++) {
            for (int i = 0; i < LOGINS_PER_BATCH; i++) {
                assertThat(new Browser()
                                .get(uri("/oauth2/authorization/keycloak"))
                                .statusCode())
                        .as("a login starts, also when the store is full")
                        .isEqualTo(302);
            }
            assertThat(alice.get(uri("/api/orders/42")).statusCode())
                    .as("alice after %d started logins", (batch + 1) * LOGINS_PER_BATCH)
                    .isEqualTo(200);
        }

        assertThat(evictedKeys()).as("the flood did reach the limit").isPositive();
    }

    private Browser login() {
        var browser = new Browser();
        var start = browser.get(uri("/oauth2/authorization/keycloak"));
        var authorization = start.headers().firstValue("Location").orElseThrow();
        KEYCLOAK.nextLogin("alice-sub", "alice", parameter(authorization, "nonce"));
        browser.get(uri("/login/oauth2/code/keycloak?code=test-code&state="
                + URLEncoder.encode(parameter(authorization, "state"), StandardCharsets.UTF_8)));
        return browser;
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private static String parameter(String uri, String name) {
        for (var pair : URI.create(uri).getRawQuery().split("&")) {
            if (pair.startsWith(name + "=")) {
                return URLDecoder.decode(pair.substring(name.length() + 1), StandardCharsets.UTF_8);
            }
        }
        throw new IllegalArgumentException(name + " is not in " + uri);
    }

    // --- Redis

    private static String redis(String... arguments) throws Exception {
        var answer = REDIS.execInContainer(
                concat(List.of("redis-cli", "--no-auth-warning", "-a", PASSWORD), List.of(arguments))
                        .toArray(String[]::new));
        return answer.getStdout();
    }

    private static long usedMemory() throws Exception {
        return info("memory", "used_memory");
    }

    private static long evictedKeys() throws Exception {
        return info("stats", "evicted_keys");
    }

    private static long info(String section, String name) throws Exception {
        return redis("INFO", section)
                .lines()
                .filter(line -> line.startsWith(name + ":"))
                .mapToLong(
                        line -> Long.parseLong(line.substring(name.length() + 1).strip()))
                .findFirst()
                .orElseThrow();
    }

    // --- the manifests

    private static List<String> kubernetesArguments() {
        return strings(container("../k8s/redis.yaml").get("args"));
    }

    private static String kubernetesMemoryLimit() {
        return (String) map(map(container("../k8s/redis.yaml").get("resources")).get("limits"))
                .get("memory");
    }

    /** Kubernetes puts the value of the environment variable there. */
    private static String withPassword(String value) {
        return value.replace("$(REDIS_PASSWORD)", PASSWORD);
    }

    private static Map<String, Object> environment(Map<String, Object> container, String name) {
        return ((List<?>) container.getOrDefault("env", List.of()))
                .stream()
                        .map(SessionStoreIT::map)
                        .filter(variable -> name.equals(variable.get("name")))
                        .findFirst()
                        .orElse(Map.of());
    }

    private static Map<String, Object> container(String file) {
        for (var document : new Yaml().loadAll(read(file))) {
            var manifest = map(document);
            if ("Deployment".equals(manifest.get("kind"))) {
                var pod = map(map(map(manifest.get("spec")).get("template")).get("spec"));
                return map(((List<?>) pod.get("containers")).getFirst());
            }
        }
        throw new IllegalStateException("no Deployment in " + file);
    }

    private static List<String> composeArguments() {
        var services = map(map(new Yaml().load(read("../compose.yaml"))).get("services"));
        return strings(map(services.get("redis")).get("command"));
    }

    private static String argument(List<String> arguments, String name) {
        int at = arguments.indexOf(name);
        assertThat(at).as("%s in %s", name, arguments).isNotNegative();
        return arguments.get(at + 1);
    }

    /** 96mb (Redis) and 128Mi (Kubernetes) are both powers of two. */
    private static int megabytes(String size) {
        assertThat(size).matches("\\d+(mb|Mi)");
        return Integer.parseInt(size.replaceAll("\\D", ""));
    }

    private static String read(String file) {
        try {
            return Files.readString(Path.of(file));
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object yaml) {
        return (Map<String, Object>) yaml;
    }

    private static List<String> strings(Object yaml) {
        return yaml == null
                ? List.of()
                : ((List<?>) yaml).stream().map(String::valueOf).toList();
    }

    private static List<String> concat(List<String> first, List<String> second) {
        return java.util.stream.Stream.concat(first.stream(), second.stream()).toList();
    }
}
