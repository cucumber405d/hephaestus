package de.ibikus.appa.hephaestus.monolith.modular.supplier;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import de.ibikus.appa.hephaestus.monolith.modular.supplier.SupplyResult.Delivered;
import de.ibikus.appa.hephaestus.monolith.modular.supplier.SupplyResult.PermanentFailure;
import de.ibikus.appa.hephaestus.monolith.modular.supplier.SupplyResult.TransientFailure;
import de.ibikus.appa.hephaestus.monolith.modular.supplier.internal.HttpSupplierGateway;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The ACL's translation table: codes in, Forge's words out; slowness and nonsense are transient. */
class SupplierAclTest {

    HttpServer server;
    volatile String lastRequest;

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void status0IsDelivered() {
        assertThat(gateway(answer(0, 5), 0, Duration.ofSeconds(1)).order("IRON-01", 5))
                .isEqualTo(new Delivered(5));
    }

    @Test
    void status42IsPermanentlyNotDeliverable() {
        assertThat(gateway(answer(42, 0), 0, Duration.ofSeconds(1)).order("MITHRIL-01", 1))
                .isEqualTo(new PermanentFailure(PermanentFailure.NOT_DELIVERABLE));
    }

    @Test
    void status17IsAnUnknownArticle() {
        assertThat(gateway(answer(17, 0), 0, Duration.ofSeconds(1)).order("FOO", 1))
                .isEqualTo(new PermanentFailure(PermanentFailure.UNKNOWN_ARTICLE));
    }

    @Test
    void anAnswerSlowerThanTheTimeoutIsTransient() {
        assertThat(gateway(answer(0, 5), 3_000, Duration.ofSeconds(1)).order("IRON-01", 5))
                .isInstanceOf(TransientFailure.class);
    }

    @Test
    void nonsenseIsTransient() {
        assertThat(gateway("<html>maintenance</html>", 0, Duration.ofSeconds(1)).order("IRON-01", 5))
                .isInstanceOf(TransientFailure.class);
    }

    @Test
    void anUnreachableSupplierIsTransient() {
        assertThat(new HttpSupplierGateway("http://127.0.0.1:1", Duration.ofSeconds(1)).order("IRON-01", 5))
                .isInstanceOf(TransientFailure.class);
    }

    private SupplierGateway gateway(String body, long delayMs, Duration timeout) {
        return gateway(200, body, delayMs, timeout);
    }

    private SupplierGateway gateway(int httpStatus, String body, long delayMs, Duration timeout) {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        server.createContext("/lieferant/bestellung", exchange -> {
            lastRequest = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            try {
                Thread.sleep(delayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            var bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(httpStatus, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        return new HttpSupplierGateway("http://127.0.0.1:" + server.getAddress().getPort(), timeout);
    }

    private static String answer(int status, int menge) {
        return "<Antwort><Status>" + status + "</Status><Liefermenge>" + menge + "</Liefermenge></Antwort>";
    }

    // global review, item 8: a material with XML characters broke the request, a 4xx was retried forever

    @Test
    void theMaterialIsEscapedInTheXml() {
        gateway(answer(17, 0), 0, Duration.ofSeconds(1)).order("A&B<1>", 1);

        assertThat(lastRequest).contains("<ArtNr>A&amp;B&lt;1&gt;</ArtNr>");
    }

    @Test
    void aClientErrorIsPermanent() {
        assertThat(gateway(400, "<Fehler>Bestellung ungueltig</Fehler>", 0, Duration.ofSeconds(1))
                        .order("IRON-01", 5))
                .isInstanceOf(PermanentFailure.class);
    }

    @Test
    void aServerErrorStaysTransient() {
        assertThat(gateway(503, "<html>busy</html>", 0, Duration.ofSeconds(1)).order("IRON-01", 5))
                .isInstanceOf(TransientFailure.class);
    }
}
