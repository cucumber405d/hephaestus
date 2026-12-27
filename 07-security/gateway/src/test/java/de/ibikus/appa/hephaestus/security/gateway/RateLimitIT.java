package de.ibikus.appa.hephaestus.security.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Threat D2: one user cannot send as many requests as they like; the limit counts in Redis, for all replicas. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RateLimitIT {

    static final int LIMIT = 5;
    static final StubBackend BACKEND = new StubBackend("backend");
    static final StubKeycloak KEYCLOAK = new StubKeycloak();

    @DynamicPropertySource
    static void wiring(DynamicPropertyRegistry registry) {
        registry.add("ORDERING_URL", BACKEND::url);
        registry.add("INVENTORY_URL", BACKEND::url);
        registry.add("RATE_LIMIT_PER_MINUTE", () -> LIMIT);
        registry.add("OAUTH2_ISSUER", KEYCLOAK::issuer);
        registry.add("OAUTH2_AUTHORIZATION_URI", () -> KEYCLOAK.url() + "/auth");
        registry.add("OAUTH2_TOKEN_URI", () -> KEYCLOAK.url() + "/token");
        registry.add("OAUTH2_JWK_SET_URI", () -> KEYCLOAK.url() + "/certs");
        registry.add("SHOP_GATEWAY_CLIENT_SECRET", () -> "test-secret");
        registry.add("REDIS_URL", TestRedis::url);
    }

    @AfterAll
    static void stopStubs() {
        BACKEND.close();
        KEYCLOAK.close();
    }

    @Value("${local.server.port}")
    int port;

    @Test
    void aUserOverTheLimitGets429AndTheBackendIsLeftAlone() {
        var greedy = login("greedy-sub", "greedy");
        for (int i = 0; i < LIMIT; i++) {
            assertThat(greedy.get(uri("/api/orders/1")).statusCode()).isEqualTo(200);
        }
        var before = BACKEND.lastRequest();

        var refused = greedy.get(uri("/api/orders/2"));

        assertThat(refused.statusCode()).isEqualTo(429);
        assertThat(refused.headers().firstValue("Content-Type")).hasValue("application/problem+json");
        assertThat(refused.headers().firstValueAsLong("Retry-After").orElseThrow())
                .isBetween(1L, 60L);
        assertThat(BACKEND.lastRequest()).isSameAs(before);
    }

    @Test
    void theLimitOfOneUserDoesNotTouchAnother() {
        var noisy = login("noisy-sub", "noisy");
        for (int i = 0; i < 3 * LIMIT; i++) {
            noisy.get(uri("/api/orders/1"));
        }

        assertThat(login("quiet-sub", "quiet").get(uri("/api/orders/1")).statusCode())
                .isEqualTo(200);
    }

    /** Only the API is counted: a page and the login still work, so the user can see what is going on. */
    @Test
    void pagesAreNotCounted() {
        var reader = login("reader-sub", "reader");
        for (int i = 0; i < 3 * LIMIT; i++) {
            assertThat(reader.get(uri("/me")).statusCode()).isEqualTo(200);
        }
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    /** Authorization Code + PKCE, as in GatewayBffIT. */
    private Browser login(String subject, String username) {
        var browser = new Browser();
        var start = browser.get(uri("/oauth2/authorization/keycloak"));
        var authorization =
                query(URI.create(start.headers().firstValue("Location").orElseThrow()));
        KEYCLOAK.nextLogin(subject, username, authorization.get("nonce"));
        var callback = browser.get(URI.create(authorization.get("redirect_uri") + "?code=test-code&state="
                + URLEncoder.encode(authorization.get("state"), StandardCharsets.UTF_8)));
        assertThat(callback.statusCode()).isEqualTo(302);
        return browser;
    }

    private static Map<String, String> query(URI uri) {
        return Arrays.stream(uri.getRawQuery().split("&"))
                .map(pair -> pair.split("=", 2))
                .collect(Collectors.toMap(
                        pair -> URLDecoder.decode(pair[0], StandardCharsets.UTF_8),
                        pair -> URLDecoder.decode(pair[1], StandardCharsets.UTF_8)));
    }
}
