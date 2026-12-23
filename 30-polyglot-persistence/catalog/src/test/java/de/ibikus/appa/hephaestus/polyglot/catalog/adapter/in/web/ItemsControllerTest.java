package de.ibikus.appa.hephaestus.polyglot.catalog.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.polyglot.catalog.application.fakes.InMemoryCardStore;
import de.ibikus.appa.hephaestus.polyglot.catalog.application.service.CardService;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Attributes;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Category;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Item;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Money;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@WebMvcTest(ItemsController.class)
@Import(CardService.class)
class ItemsControllerTest {

    private static final Instant NOW = Instant.parse("2026-12-24T10:00:00Z");
    private static final String STORE_TIME = "X-Store-Time-Us";

    @TestConfiguration
    static class Fakes {

        @Bean
        InMemoryCardStore cardStore() {
            return new InMemoryCardStore();
        }

        @Bean
        Clock clock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    InMemoryCardStore store;

    private Item sword;

    @BeforeEach
    void oneSword() {
        store.clear();
        sword = Item.create(
                "Langschwert",
                "Handgeschmiedet",
                Category.WEAPONS,
                Money.of("120.50", "EUR"),
                new Attributes(Map.of("bladeLengthCm", new BigDecimal("92.5"))));
        store.create(sword, NOW);
    }

    @Test
    void createsAnItem() {
        var result = post("""
                {"name": "Harnisch", "category": "ARMOR", "price": {"amount": "900", "currency": "EUR"},
                 "attributes": {"plates": 12, "weightKg": 18.25}}""");

        assertThat(result).hasStatus(201).hasHeader("ETag", "\"1\"").containsHeader(STORE_TIME);
        assertThat(result).bodyJson().extractingPath("$.price.amount").isEqualTo("900.00");
        assertThat(result).bodyJson().extractingPath("$.attributes.weightKg").isEqualTo(18.25);
        assertThat(result.getResponse().getHeader("Location")).startsWith("/api/items/");
        assertThat(store.checksum()).startsWith("2:");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{}",
                "not json",
                "{'name': 'X', 'category': 'BOATS', 'price': {'amount': '1', 'currency': 'EUR'}, 'attributes': {}}",
                "{'name': 'X', 'category': 'ARMOR', 'price': {'amount': '1', 'currency': 'EUR'}, 'attributes': {}}",
                "{'name': 'X', 'category': 'ARMOR', 'price': {'amount': '1', 'currency': 'EUR'},"
                        + " 'attributes': {'plates': null}}",
                "{'name': 'X', 'category': 'ARMOR', 'price': {'amount': '1', 'currency': 'EUR'},"
                        + " 'attributes': {'plates': [1]}}",
                "{'name': 'X', 'category': 'ARMOR', 'attributes': {'plates': 1}}"
            })
    void rejectsAWrongItem(String body) {
        assertProblem(post(body.replace('\'', '"')), 400, "invalid-request");
        assertThat(store.checksum()).startsWith("1:");
    }

    @Test
    void showsAnItemWithItsVersion() {
        var result = mvc.get().uri(path("")).exchange();

        assertThat(result).hasStatusOk().hasHeader("ETag", "\"1\"").containsHeader(STORE_TIME);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.attributes.bladeLengthCm")
                .isEqualTo(92.5);
        assertProblem(
                mvc.get().uri("/api/items/00000000-0000-7000-8000-000000000000").exchange(), 404, "not-found");
    }

    @Test
    void changesThePriceOfTheExpectedVersion() {
        var result = put(path("/price"), "\"1\"", "{\"amount\": \"99\", \"currency\": \"EUR\"}");

        assertThat(result).hasStatusOk().hasHeader("ETag", "\"2\"").containsHeader(STORE_TIME);
        var history = mvc.get().uri(path("/prices")).exchange();
        assertThat(history).bodyJson().extractingPath("$[1].amount").isEqualTo("99.00");
        assertThat(history).bodyJson().extractingPath("$[1].at").isEqualTo("2026-12-24T10:00:00Z");
    }

    @Test
    void changeNeedsTheCurrentVersion() {
        var price = "{\"amount\": \"99\", \"currency\": \"EUR\"}";

        assertProblem(put(path("/price"), null, price), 428, "precondition-required");
        assertProblem(put(path("/price"), "\"7\"", price), 412, "precondition-failed");
        assertProblem(put(path("/price"), "*", price), 412, "precondition-failed");
        assertProblem(put(path("/attributes/steel"), "\"7\"", "{\"value\": \"C60\"}"), 412, "precondition-failed");
        assertThat(store.find(sword.id())).contains(sword);
    }

    @Test
    void setsOneAttribute() {
        assertThat(put(path("/attributes/weightKg"), "\"1\"", "{\"value\": 1.4}"))
                .hasStatusOk()
                .hasHeader("ETag", "\"2\"")
                .bodyJson()
                .extractingPath("$.attributes.weightKg")
                .isEqualTo(1.4);
        assertProblem(put(path("/attributes/plates"), "\"2\"", "{\"value\": 12}"), 400, "invalid-request");
        assertProblem(put(path("/attributes/steel"), "\"2\"", "{}"), 400, "invalid-request");
    }

    @Test
    void deletesAnItem() {
        assertThat(mvc.delete().uri(path("")).exchange()).hasStatus(204);
        assertThat(store.find(sword.id())).isEmpty();
    }

    @Test
    void findsByAttribute() {
        assertThat(list("category=WEAPONS&attribute=bladeLengthCm&eq=92.50"))
                .hasStatusOk()
                .containsHeader(STORE_TIME)
                .bodyJson()
                .extractingPath("$[0].id")
                .isEqualTo(sword.id().value().toString());
        assertThat(list("category=WEAPONS&attribute=bladeLengthCm&from=90&to=95"))
                .bodyJson()
                .extractingPath("$.length()")
                .isEqualTo(1);
        assertThat(list("category=WEAPONS&attribute=bladeLengthCm&from=93"))
                .bodyJson()
                .extractingPath("$.length()")
                .isEqualTo(0);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "category=WEAPONS&attribute=bladeLengthCm",
                "category=WEAPONS&attribute=bladeLengthCm&eq=90&from=80",
                "category=WEAPONS&attribute=colour&eq=red",
                "category=BOATS&attribute=steel&eq=C60",
                "category=WEAPONS&attribute=steel&eq=C60&limit=0",
                "category=WEAPONS&attribute=steel&eq=C60&limit=101",
                "attribute=steel&eq=C60"
            })
    void rejectsAWrongFilter(String query) {
        assertProblem(list(query), 400, "invalid-request");
    }

    @Test
    void tellsTheChecksum() {
        assertThat(mvc.get().uri("/api/items/checksum").exchange())
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.checksum")
                .isEqualTo(store.checksum());
    }

    private String path(String suffix) {
        return "/api/items/" + sword.id().value() + suffix;
    }

    private MvcTestResult list(String query) {
        return mvc.get().uri("/api/items?" + query).exchange();
    }

    private MvcTestResult post(String body) {
        return mvc.post()
                .uri("/api/items")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    private MvcTestResult put(String path, String ifMatch, String body) {
        var request =
                mvc.put().uri(path).contentType(MediaType.APPLICATION_JSON).content(body);
        return (ifMatch == null ? request : request.header("If-Match", ifMatch)).exchange();
    }

    private static void assertProblem(MvcTestResult result, int status, String type) {
        assertThat(result).hasStatus(status);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.type")
                .isEqualTo("https://hephaestus.ibikus.de/problems/" + type);
    }
}
