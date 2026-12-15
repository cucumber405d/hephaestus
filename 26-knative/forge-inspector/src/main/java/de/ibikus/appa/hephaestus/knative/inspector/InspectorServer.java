package de.ibikus.appa.hephaestus.knative.inspector;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.cloudevents.CloudEvent;
import io.cloudevents.http.HttpMessageFactory;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;

/** The JDK HTTP server in front of the {@link Inspector}: POST / takes a CloudEvent (binary or structured mode). */
public final class InspectorServer {

    private InspectorServer() {}

    /** Starts the server on the port (0 = any free port) with a virtual thread per request. */
    public static HttpServer start(int port, Inspector inspector) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
            server.createContext("/healthz", exchange -> respond(exchange, 200, "ok"));
            server.createContext("/", exchange -> handle(exchange, inspector));
            server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void handle(HttpExchange exchange, Inspector inspector) throws IOException {
        if (!"POST".equals(exchange.getRequestMethod())) {
            respond(exchange, 405, "POST a CloudEvent");
            return;
        }
        byte[] body = exchange.getRequestBody().readAllBytes();
        CloudEvent event;
        try {
            // The JDK capitalizes header names ("Ce-id"); the SDK looks for "ce-" and "content-type"
            event = HttpMessageFactory.createReader(
                            forEach -> exchange.getRequestHeaders().forEach((name, values) -> {
                                String key = name.toLowerCase(Locale.ROOT);
                                values.forEach(value -> forEach.accept(key, value));
                            }),
                            body)
                    .toEvent();
        } catch (RuntimeException e) {
            respond(exchange, 400, "not a CloudEvent: " + e.getMessage());
            return;
        }
        Inspector.Result result = inspector.handle(event);
        if (result.status() / 100 == 2) {
            // No body on success: a Knative Broker reads a non-empty 2xx answer as a reply event and rejects plain
            // text with a 502. The log line is the record.
            exchange.sendResponseHeaders(result.status(), -1);
            exchange.close();
            return;
        }
        respond(exchange, result.status(), result.message());
    }

    private static void respond(HttpExchange exchange, int status, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().put("content-type", List.of("text/plain; charset=utf-8"));
        exchange.sendResponseHeaders(status, bytes.length);
        try (var out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
