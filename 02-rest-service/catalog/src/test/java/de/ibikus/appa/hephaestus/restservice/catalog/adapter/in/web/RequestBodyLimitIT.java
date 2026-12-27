package de.ibikus.appa.hephaestus.restservice.catalog.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.restservice.catalog.PostgresTestcontainers;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** The size of a request body is limited, on a real Tomcat: chunked transfer does not exist in MockMvc. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainers.class)
class RequestBodyLimitIT {

    private static final int LIMIT = 64 * 1024;

    private final HttpClient http =
            HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    @Value("${local.server.port}")
    int port;

    @Test
    void aBodyThatAnnouncesTooManyBytesIsRefused() throws Exception {
        assertTooLarge(post("/api/categories", BodyPublishers.ofString(categoryOfSize(LIMIT + 1))));
    }

    /** Without Content-Length the size is known only by counting. */
    @Test
    void aChunkedBodyIsRefusedAsSoonAsItIsTooLarge() throws Exception {
        assertTooLarge(post("/api/categories", chunked(categoryOfSize(LIMIT + 1))));
    }

    /** An unknown field is ignored by the mapping, so its size must be limited before the mapping. */
    @Test
    void aLargeUnknownFieldDoesNotSlipThrough() throws Exception {
        var body = "{\"name\":\"" + UUID.randomUUID() + "\",\"junk\":\"" + "x".repeat(1_000_000) + "\"}";

        assertTooLarge(post("/api/categories", chunked(body)));
    }

    @Test
    void aBodyOfExactlyTheLimitIsAccepted() throws Exception {
        assertThat(post("/api/categories", BodyPublishers.ofString(categoryOfSize(LIMIT)))
                        .statusCode())
                .isEqualTo(201);
        assertThat(post("/api/categories", chunked(categoryOfSize(LIMIT))).statusCode())
                .isEqualTo(201);
    }

    /** The limit must not refuse what the contract allows: every character of the longest texts escaped as \\uXXXX. */
    @Test
    void theLongestItemOfTheContractFits() throws Exception {
        var category = post("/api/categories", BodyPublishers.ofString(categoryOfSize(100)));
        var location = category.headers().firstValue("Location").orElseThrow();
        var categoryId = location.substring(location.lastIndexOf('/') + 1);
        var item = """
                {"name":"%s","description":"%s","price":{"amount":"1","currency":"EUR"},"categoryId":"%s"}""".formatted("\\u0416".repeat(200), "\\u0416".repeat(2000), categoryId);

        assertThat(post("/api/items", BodyPublishers.ofString(item)).statusCode())
                .isEqualTo(201);
    }

    private static void assertTooLarge(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(413);
        assertThat(response.headers().firstValue("Content-Type")).contains("application/problem+json");
        assertThat(response.body())
                .contains("\"type\":\"https://hephaestus.ibikus.de/problems/content-too-large\"")
                .contains("\"status\":413");
    }

    /** Valid JSON of exactly that many bytes; the rest is white space. */
    private static String categoryOfSize(int bytes) {
        var json = "{\"name\":\"" + UUID.randomUUID() + "\"}";
        return json + " ".repeat(bytes - json.length());
    }

    /** Of unknown length, so HTTP/1.1 sends it chunked. */
    private static BodyPublisher chunked(String body) {
        return BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)));
    }

    private HttpResponse<String> post(String path, BodyPublisher body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .POST(body)
                .build();
        return http.send(request, BodyHandlers.ofString());
    }
}
