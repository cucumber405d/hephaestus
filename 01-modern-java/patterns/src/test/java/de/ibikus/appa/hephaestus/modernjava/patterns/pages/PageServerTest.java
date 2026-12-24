package de.ibikus.appa.hephaestus.modernjava.patterns.pages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(20)
class PageServerTest {

    private static final List<Order> ORDERS =
            List.of(new Order("7", "Anna", "sword"), new Order("8", "<script>alert(1)</script>", "shield & helmet"));

    private final HttpClient browser =
            HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build();
    private PageServer server;

    @BeforeEach
    void start() throws IOException {
        server = new PageServer(Map.of("/orders", new OrderListPage(ORDERS), "/orders/", new OrderPage(ORDERS)));
    }

    @AfterEach
    void stop() {
        browser.close();
        server.close();
    }

    private HttpResponse<String> get(String path) throws Exception {
        return browser.send(HttpRequest.newBuilder(uri(path)).build(), BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + server.port() + path);
    }

    @Test
    void everyPageHasAControllerOfItsOwn() throws Exception {
        var list = get("/orders");
        var one = get("/orders/7");

        assertThat(list.statusCode()).isEqualTo(200);
        assertThat(list.headers().firstValue("Content-Type")).contains("text/html; charset=utf-8");
        assertThat(list.body())
                .contains("<h1>2 orders</h1>")
                .containsSubsequence("<a href=\"/orders/7\">sword</a>", "<a href=\"/orders/8\">");
        assertThat(one.body()).contains("<h1>Order 7</h1>", "sword for Anna").doesNotContain("shield");
    }

    /** What a customer has typed is text, not a part of the page. */
    @Test
    void dataCannotBecomeMarkup() throws Exception {
        assertThat(get("/orders/8").body())
                .contains("shield &amp; helmet for &lt;script&gt;alert(1)&lt;/script&gt;")
                .doesNotContain("<script>");
    }

    @Test
    void whatNoControllerKnowsIsNotFound() throws Exception {
        assertThat(get("/orders/99").statusCode()).isEqualTo(404);
        assertThat(get("/orders-old").statusCode()).isEqualTo(404);
        assertThat(get("/").statusCode()).isEqualTo(404);
    }

    @Test
    void pagesAreOnlyRead() throws Exception {
        var request = HttpRequest.newBuilder(uri("/orders"))
                .POST(BodyPublishers.noBody())
                .build();

        assertThat(browser.send(request, BodyHandlers.ofString()).statusCode()).isEqualTo(405);
    }

    @Test
    void closingFreesThePort() {
        server.close();

        assertThatThrownBy(() -> get("/orders")).isInstanceOf(IOException.class);
    }

    @Test
    void aMissingTemplateIsNamed() {
        assertThatThrownBy(() -> Template.file("invoice.html"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("invoice.html");
    }

    @Test
    void theTemplateIsAPageWithGaps() {
        var template = new Template("<p title=\"${customer}\">${customer} wants ${product}</p>");

        assertThat(template.fill(Map.of("customer", "O'Neil \"Bob\"", "product", "${customer} $1")))
                .isEqualTo(new Html("<p title=\"O&#39;Neil &quot;Bob&quot;\">"
                        + "O&#39;Neil &quot;Bob&quot; wants ${customer} $1</p>"));
    }

    @Test
    void markupFromAnotherTemplateStaysMarkup() {
        assertThat(new Template("<ul>${rows}</ul>").fill(Map.of("rows", new Html("<li>sword</li>"))))
                .isEqualTo(new Html("<ul><li>sword</li></ul>"));
    }

    @Test
    void aGapWithoutDataIsAnError() {
        assertThatThrownBy(() -> new Template("${customer}").fill(Map.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("customer");
    }
}
