package de.ibikus.appa.hephaestus.knative.inspector;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class InspectorServerTest {

    private final HttpClient client = HttpClient.newHttpClient();
    private HttpServer server;
    private URI base;

    @BeforeEach
    void start() {
        server = InspectorServer.start(0, new Inspector());
        base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void binaryEventIs202() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(base.resolve("/"))
                .header("ce-specversion", "1.0")
                .header("ce-id", "b-1")
                .header("ce-source", "/hephaestus/forge")
                .header("ce-type", Inspector.MAINTENANCE)
                .header("content-type", "text/plain")
                .POST(HttpRequest.BodyPublishers.ofString("furnace-2"))
                .build();
        assertThat(send(request).statusCode()).isEqualTo(202);
    }

    @Test
    void acceptedEventHasNoBody() throws Exception {
        // A Knative Broker reads a non-empty 2xx answer as a reply event; plain text there turns delivery into a 502
        HttpRequest request = HttpRequest.newBuilder(base.resolve("/"))
                .header("ce-specversion", "1.0")
                .header("ce-id", "b-2")
                .header("ce-source", "/hephaestus/forge")
                .header("ce-type", Inspector.INSPECTION)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<String> response = send(request);
        assertThat(response.statusCode()).isEqualTo(202);
        assertThat(response.body()).isEmpty();
    }

    @Test
    void structuredEventIs202() throws Exception {
        String json = """
                {"specversion":"1.0","id":"s-1","source":"/hephaestus/forge",
                 "type":"%s","datacontenttype":"text/plain","data":"furnace-3"}""".formatted(Inspector.INSPECTION);
        assertThat(send(structured(json)).statusCode()).isEqualTo(202);
    }

    @Test
    void structuredWithoutTypeIs400() throws Exception {
        String json = """
                {"specversion":"1.0","id":"s-2","source":"/hephaestus/forge"}""";
        assertThat(send(structured(json)).statusCode()).isEqualTo(400);
    }

    @Test
    void emptyBodyIs400() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(base.resolve("/"))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        assertThat(send(request).statusCode()).isEqualTo(400);
    }

    @Test
    void healthzIs200() throws Exception {
        HttpRequest request =
                HttpRequest.newBuilder(base.resolve("/healthz")).GET().build();
        assertThat(send(request).statusCode()).isEqualTo(200);
    }

    private HttpRequest structured(String json) {
        return HttpRequest.newBuilder(base.resolve("/"))
                .header("content-type", "application/cloudevents+json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
    }

    private HttpResponse<String> send(HttpRequest request) throws Exception {
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
