package de.ibikus.appa.hephaestus.modernjava.patterns.pages;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * The web server of the JDK on a free port of the loopback interface. It looks up the controller by the path and does
 * nothing else: no common entrance with sign-in or logging, as a front controller would have.
 */
public final class PageServer implements AutoCloseable {

    private final HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);

    /** @param pages path → controller; the longest path that fits wins */
    public PageServer(Map<String, PageController> pages) throws IOException {
        pages.forEach((path, controller) -> server.createContext(path, exchange -> answer(path, controller, exchange)));
        server.start();
    }

    public int port() {
        return server.getAddress().getPort();
    }

    private static void answer(String path, PageController controller, HttpExchange exchange) throws IOException {
        try (exchange) {
            if (!exchange.getRequestMethod().equals("GET")) {
                exchange.sendResponseHeaders(405, -1);
                return;
            }
            var page = controller.show(exchange.getRequestURI().getPath().substring(path.length()));
            if (page.isEmpty()) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            var body = page.get().markup().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
