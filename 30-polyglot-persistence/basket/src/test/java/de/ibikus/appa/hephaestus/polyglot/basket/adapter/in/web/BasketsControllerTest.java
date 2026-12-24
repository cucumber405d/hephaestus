package de.ibikus.appa.hephaestus.polyglot.basket.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.ibikus.appa.hephaestus.polyglot.basket.application.port.out.BasketStore;
import de.ibikus.appa.hephaestus.polyglot.basket.domain.BasketId;
import de.ibikus.appa.hephaestus.polyglot.basket.domain.InvalidQuantityException;
import de.ibikus.appa.hephaestus.polyglot.basket.domain.QuantityChange;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@WebMvcTest(BasketsController.class)
class BasketsControllerTest {

    private static final String HAMMER = "0198a000-0000-7000-8000-000000000001";

    @Autowired
    MockMvcTester mvc;

    @MockitoBean
    BasketStore baskets;

    private final BasketId basket = new BasketId(UUID.randomUUID());

    @Test
    void changesAQuantity() {
        when(baskets.change(basket, new QuantityChange(UUID.fromString(HAMMER), 2)))
                .thenReturn(Map.of(UUID.fromString(HAMMER), 5));

        var result = post("{\"itemId\": \"" + HAMMER + "\", \"delta\": 2}");

        assertThat(result).hasStatusOk();
        assertThat(result)
                .bodyJson()
                .extractingPath("$.id")
                .isEqualTo(basket.value().toString());
        assertThat(result).bodyJson().extractingPath("$.items[0].itemId").isEqualTo(HAMMER);
        assertThat(result).bodyJson().extractingPath("$.items[0].quantity").isEqualTo(5);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{}",
                "{'itemId': '0198a000-0000-7000-8000-000000000001'}",
                "{'itemId': '0198a000-0000-7000-8000-000000000001', 'delta': 0}",
                "{'itemId': '0198a000-0000-7000-8000-000000000001', 'delta': 1.5}",
                "{'itemId': '0198a000-0000-7000-8000-000000000001', 'delta': 99999999999}",
                "{'itemId': 'hammer', 'delta': 1}"
            })
    void rejectsAWrongChange(String body) {
        assertProblem(post(body.replace('\'', '"')), 400, "invalid-request");
        verifyNoInteractions(baskets);
    }

    @Test
    void tooManyPiecesAreABadRequest() {
        when(baskets.change(any(), any())).thenThrow(new InvalidQuantityException("at most 999"));

        assertProblem(post("{\"itemId\": \"" + HAMMER + "\", \"delta\": 1}"), 400, "invalid-request");
    }

    @Test
    void showsAnUnknownBasketAsEmpty() {
        when(baskets.find(basket)).thenReturn(Map.of());

        assertThat(get()).hasStatusOk().bodyJson().extractingPath("$.items").isEqualTo(List.of());
    }

    @Test
    void deletesABasket() {
        assertThat(mvc.delete().uri(path("")).exchange()).hasStatus(204);
        verify(baskets).delete(basket);
    }

    @Test
    void storeThatIsDownIs503() {
        when(baskets.find(any())).thenThrow(new DataAccessResourceFailureException("valkey:6379 refused"));

        assertProblem(get(), 503, "store-unavailable");
        assertThat(get()).bodyText().doesNotContain("6379");
    }

    private String path(String suffix) {
        return "/api/baskets/" + basket.value() + suffix;
    }

    private MvcTestResult get() {
        return mvc.get().uri(path("")).exchange();
    }

    private MvcTestResult post(String body) {
        return mvc.post()
                .uri(path("/items"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    private static void assertProblem(MvcTestResult result, int status, String type) {
        assertThat(result).hasStatus(status);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.type")
                .isEqualTo("https://hephaestus.ibikus.de/problems/" + type);
    }
}
