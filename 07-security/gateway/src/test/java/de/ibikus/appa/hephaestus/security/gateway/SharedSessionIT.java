package de.ibikus.appa.hephaestus.security.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Twelve-Factor VI: the gateway keeps no state of its own. Two instances share the session store, so a user who
 * logged in through one is served by the other - any replica behind the load balancer will do, no sticky sessions.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SharedSessionIT {

    static final StubBackend ORDERING = new StubBackend("ordering");
    static final StubBackend INVENTORY = new StubBackend("inventory");
    static final StubKeycloak KEYCLOAK = new StubKeycloak();

    @DynamicPropertySource
    static void wiring(DynamicPropertyRegistry registry) {
        settings().forEach((name, value) -> registry.add(name, () -> value));
    }

    /** The configuration both instances get: same backends, same Keycloak, same session store. */
    static Map<String, Object> settings() {
        var settings = new LinkedHashMap<String, Object>();
        settings.put("ORDERING_URL", ORDERING.url());
        settings.put("INVENTORY_URL", INVENTORY.url());
        settings.put("OAUTH2_ISSUER", KEYCLOAK.issuer());
        settings.put("OAUTH2_AUTHORIZATION_URI", KEYCLOAK.url() + "/auth");
        settings.put("OAUTH2_TOKEN_URI", KEYCLOAK.url() + "/token");
        settings.put("OAUTH2_JWK_SET_URI", KEYCLOAK.url() + "/certs");
        settings.put("SHOP_GATEWAY_CLIENT_SECRET", "test-secret");
        settings.put("REDIS_URL", TestRedis.url());
        return settings;
    }

    @AfterAll
    static void stopStubs() {
        ORDERING.close();
        INVENTORY.close();
        KEYCLOAK.close();
    }

    @Value("${local.server.port}")
    int port;

    @Test
    void aSessionStartedOnOneInstanceIsValidOnAnother() {
        try (var second = new SpringApplicationBuilder(GatewayApplication.class)
                .properties(settings())
                .run("--server.port=0")) {
            var secondPort = second.getEnvironment().getRequiredProperty("local.server.port", Integer.class);
            var browser = loginAt(port, "alice-sub", "alice");

            var me = browser.get(URI.create("http://localhost:" + secondPort + "/me"));

            assertThat(me.statusCode()).isEqualTo(200);
            assertThat(me.body()).contains("\"name\":\"alice\"");
        }
    }

    /** Authorization Code + PKCE through the first instance, as in GatewayBffIT. */
    private Browser loginAt(int gatewayPort, String subject, String username) {
        var browser = new Browser();
        var start = browser.get(URI.create("http://localhost:" + gatewayPort + "/oauth2/authorization/keycloak"));
        assertThat(start.statusCode()).isEqualTo(302);
        var authorization =
                query(URI.create(start.headers().firstValue("Location").orElseThrow()));
        KEYCLOAK.nextLogin(subject, username, authorization.get("nonce"));
        var callback = browser.get(URI.create(authorization.get("redirect_uri") + "?code=test-code&state="
                + URLEncoder.encode(authorization.get("state"), StandardCharsets.UTF_8)));
        assertThat(callback.statusCode()).isEqualTo(302);
        assertThat(callback.headers().firstValue("Location"))
                .hasValueSatisfying(location -> assertThat(location).doesNotContain("error"));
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
