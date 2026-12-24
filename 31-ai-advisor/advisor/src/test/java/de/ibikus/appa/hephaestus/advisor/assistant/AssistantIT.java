package de.ibikus.appa.hephaestus.advisor.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import de.ibikus.appa.hephaestus.advisor.assistant.application.port.out.ItemTools;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.ItemFact;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** The assistant against the real workshop and a real database; only the model follows a script. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainers.class, AssistantIT.Fakes.class})
class AssistantIT {

    @TestConfiguration(proxyBeanMethods = false)
    static class Fakes {
        @Bean
        @Primary
        FakeEmbeddings fakeEmbeddings() {
            return new FakeEmbeddings();
        }

        @Bean
        @Primary
        ScriptedChatModel scriptedChatModel() {
            return new ScriptedChatModel();
        }

        @Bean
        @Primary
        Clock movableClock() {
            return new Clock() {
                @Override
                public ZoneId getZone() {
                    return ZoneOffset.UTC;
                }

                @Override
                public Clock withZone(ZoneId zone) {
                    return this;
                }

                @Override
                public Instant instant() {
                    return Instant.now().plus(later);
                }
            };
        }
    }

    private static final String ROUTE_ITEMS = "{\"route\": \"ITEMS\", \"query\": \"Hammer\"}";
    private static final String ROUTE_HANDBOOK = "{\"route\": \"HANDBOOK\", \"query\": \"Rückgabe Frist\"}";

    private static RunningWorkshop workshop;
    private static volatile Duration later = Duration.ZERO;

    @Autowired
    MockMvc mvc;

    @Autowired
    ScriptedChatModel model;

    @Autowired
    ItemTools tools;

    @Autowired
    JdbcClient jdbc;

    private final UUID conversation = UUID.randomUUID();

    @BeforeAll
    static void startWorkshop() throws Exception {
        workshop = new RunningWorkshop();
    }

    @AfterAll
    static void stopWorkshop() throws Exception {
        workshop.close();
    }

    @DynamicPropertySource
    static void url(DynamicPropertyRegistry registry) {
        registry.add("advisor.workshop.url", () -> workshop.url());
        registry.add("advisor.workshop.timeout", () -> "3s");
    }

    private static boolean running;

    @BeforeEach
    void workshopRuns() throws Exception {
        later = Duration.ZERO;
        if (!running) {
            // The context has started without the workshop: that it answers now proves "found later"
            assertThat(ask(ROUTE_ITEMS).getContentAsString()).contains("nicht erreichbar", "\"refused\":true");
            workshop.start();
            running = true;
        }
        for (int i = 0;
                i < 100
                        && jdbc.sql("select count(distinct page) from section")
                                        .query(Integer.class)
                                        .single()
                                < 15;
                i++) {
            Thread.sleep(100);
        }
        model.prompts.clear();
    }

    @Test
    void toolsAreDescribedAndCalledOverMcp() {
        try (var toolbox = tools.open()) {
            assertThat(toolbox.tools())
                    .extracting(ItemTools.Tool::name)
                    .containsExactlyInAnyOrder("findItems", "stockOf");
            assertThat(toolbox.tools())
                    .allSatisfy(tool -> assertThat(tool.schema()).contains("properties"));
            assertThat(toolbox.call("findItems", "{\"text\":\"Hammer\"}").items())
                    .extracting(ItemFact::id)
                    .contains("HA-301", "HA-302", "HA-303");
            assertThat(toolbox.call("stockOf", "{\"itemId\":\"HA-301\"}").items())
                    .extracting(ItemFact::stock)
                    .containsExactly(15);
            assertThat(toolbox.call("stockOf", "{\"itemId\":\"XX-1\"}")).satisfies(result -> {
                assertThat(result.items()).isEmpty();
                assertThat(result.text()).contains("XX-1");
            });
            assertThat(toolbox.call("dropBasket", "{}").text()).contains("gibt es nicht");
            assertThat(toolbox.call("findItems", "{broken").text()).contains("JSON");
        }
    }

    @Test
    void answersFromTheHandbookWithItsSource() throws Exception {
        var body = ask(ROUTE_HANDBOOK, answer("30 Tage.", "\"rueckgabe#frist\"", "", "", 0))
                .getContentAsString();
        assertThat(JsonPath.<String>read(body, "$.answer")).isEqualTo("30 Tage.");
        assertThat(JsonPath.<List<String>>read(body, "$.sources[*].id")).containsExactly("rueckgabe#frist");
        assertThat(JsonPath.<Integer>read(body, "$.usage.tokens")).isEqualTo(220);
        assertThat(JsonPath.<Boolean>read(body, "$.refused")).isFalse();
    }

    /** A model of the first evaluation returned the instruction in place of the question, and the search looked for that. */
    @Test
    void withoutAConversationTheQuestionIsSearchedAsItWasAsked() throws Exception {
        model.says("{\"route\": \"HANDBOOK\", \"query\": \"Ein Satz, den man versteht.\"}");
        model.says(answer("30 Tage.", "\"rueckgabe#frist\"", "", "", 0));
        post(conversation, "Rückgabe: Frist");
        assertThat(model.user(1)).contains("rueckgabe#frist");
        model.says("{\"route\": \"HANDBOOK\", \"query\": \"Stahlsorten Damast\"}");
        model.says(answer("Zwei Stähle.", "\"stahl#damast\"", "", "", 0));
        post(conversation, "Und woraus ist er?");
        assertThat(model.user(3)).contains("stahl#damast");
    }

    /** "How is an anvil delivered?" is about an item, and the answer is in the handbook. */
    @Test
    void aQuestionAboutAnItemSeesTheHandbookToo() throws Exception {
        model.says(ROUTE_ITEMS).wants("findItems", "{\"text\":\"Amboss\"}");
        model.says("FERTIG", answer("Per Spedition für 89 Euro.", "\"versand#spedition\"", "\"AM-321\"", "", 0));
        var body = post(conversation, "Schwere Artikel: liefert eine Spedition den Amboss?")
                .getContentAsString();
        assertThat(model.user(3)).contains("<artikel id=\"AM-321\" preis=\"690,00 Euro\"", "versand#spedition");
        assertThat(JsonPath.<List<String>>read(body, "$.sources[*].id")).containsExactly("versand#spedition");
        assertThat(JsonPath.<List<String>>read(body, "$.items[*].id")).containsExactly("AM-321");
    }

    @Test
    void oneRepairThenRefusal() throws Exception {
        var invented = answer("Nur heute 5 Euro.", "\"rueckgabe#frist\"", "", "", 0);
        var body = ask(ROUTE_HANDBOOK, invented, invented).getContentAsString();
        assertThat(JsonPath.<Boolean>read(body, "$.refused")).isTrue();
        assertThat(body).doesNotContain("5 Euro");
        assertThat(model.prompts).hasSize(3);
        assertThat(model.user(2)).contains("5 Euro ist nicht belegt");

        body = ask(ROUTE_HANDBOOK, "not json", answer("30 Tage.", "\"rueckgabe#frist\"", "", "", 0))
                .getContentAsString();
        assertThat(JsonPath.<Boolean>read(body, "$.refused")).isFalse();
    }

    @Test
    void offTopicEndsAfterTheRoute() throws Exception {
        var body = ask("{\"route\": \"OTHER\", \"query\": \"Wetter\"}").getContentAsString();
        assertThat(JsonPath.<Boolean>read(body, "$.refused")).isTrue();
        assertThat(model.prompts).hasSize(1);
    }

    @Test
    void wishBecomesAProposalAndTheBasketStaysEmptyUntilConfirmed() throws Exception {
        var proposal = proposeHammers(2);
        assertThat(basket()).doesNotContain("HA-301");
        var confirmed = confirm(proposal);
        assertThat(confirmed.getStatus()).isEqualTo(200);
        assertThat(JsonPath.<List<Integer>>read(confirmed.getContentAsString(), "$.items[*].quantity"))
                .containsExactly(2);
    }

    @Test
    void confirmingAgainAndInParallelPutsOnce() throws Exception {
        var proposal = proposeHammers(1);
        Callable<Integer> confirm = () -> confirm(proposal).getStatus();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (var status : pool.invokeAll(Collections.nCopies(8, confirm))) {
                assertThat(status.get()).isEqualTo(200);
            }
        }
        later = Duration.ofHours(1);
        var again = confirm(proposal);
        assertThat(again.getStatus()).isEqualTo(200);
        assertThat(JsonPath.<List<Integer>>read(again.getContentAsString(), "$.items[*].quantity"))
                .containsExactly(1);
    }

    /** The workshop has put it into the basket, but its answer got lost: the state is SENT. */
    @Test
    void lostResponseThenConfirmPutsOnce() throws Exception {
        var proposal = proposeHammers(1);
        confirm(proposal);
        jdbc.sql("update proposal set state = 'SENT' where id = :id")
                .param("id", UUID.fromString(proposal))
                .update();
        later = Duration.ofHours(1);
        var again = confirm(proposal);
        assertThat(again.getStatus()).isEqualTo(200);
        assertThat(JsonPath.<List<Integer>>read(again.getContentAsString(), "$.items[*].quantity"))
                .containsExactly(1);
    }

    @Test
    void lateConfirmationIs410AndAnUnknownOneIs404() throws Exception {
        var proposal = proposeHammers(1);
        later = Duration.ofMinutes(11);
        assertThat(confirm(proposal).getStatus()).isEqualTo(410);
        assertThat(basket()).doesNotContain("HA-301");
        assertThat(confirm(UUID.randomUUID().toString()).getStatus()).isEqualTo(404);
    }

    @Test
    void anotherPriceIs409WithTheNewOne() throws Exception {
        var proposal = proposeHammers(1);
        jdbc.sql("update proposal set price = 1 where id = :id")
                .param("id", UUID.fromString(proposal))
                .update();
        var refused = confirm(proposal);
        assertThat(refused.getStatus()).isEqualTo(409);
        assertThat(JsonPath.<Double>read(refused.getContentAsString(), "$.price"))
                .isEqualTo(68.0);
        assertThat(basket()).doesNotContain("HA-301");
    }

    @Test
    void workshopDownRefusesItemsButAnswersHandbook() throws Exception {
        var proposal = proposeHammers(1);
        workshop.stop();
        try {
            assertThat(ask(ROUTE_ITEMS).getContentAsString()).contains("nicht erreichbar");
            assertThat(ask(ROUTE_HANDBOOK, answer("30 Tage.", "\"rueckgabe#frist\"", "", "", 0))
                            .getContentAsString())
                    .contains("\"refused\":false");
            assertThat(confirm(proposal).getStatus()).isEqualTo(503);
        } finally {
            workshop.start();
        }
        assertThat(confirm(proposal).getStatus()).isEqualTo(200);
        assertThat(ask(ROUTE_HANDBOOK, answer("30 Tage.", "\"rueckgabe#frist\"", "", "", 0))
                        .getStatus())
                .isEqualTo(200);
    }

    @Test
    void badRequestsAre400() throws Exception {
        assertThat(post("{}").getStatus()).isEqualTo(400);
        assertThat(post("{\"conversationId\":\"%s\",\"message\":\" \"}".formatted(conversation))
                        .getStatus())
                .isEqualTo(400);
        assertThat(post("{\"conversationId\":\"%s\",\"message\":\"%s\"}".formatted(conversation, "a".repeat(2_001)))
                        .getStatus())
                .isEqualTo(400);
    }

    private String proposeHammers(int quantity) throws Exception {
        model.says(ROUTE_ITEMS).wants("findItems", "{\"text\":\"Schmiedehammer\"}");
        var body = ask("FERTIG", answer("Bitte bestätigen Sie.", "", "\"HA-301\"", "HA-301", quantity))
                .getContentAsString();
        assertThat(JsonPath.<Double>read(body, "$.proposal.price")).isEqualTo(68.0);
        return JsonPath.read(body, "$.proposal.id");
    }

    private static String answer(String text, String sources, String items, String wish, int quantity) {
        return """
                {"answerable": true, "text": "%s", "sources": [%s], "items": [%s], "wishItem": "%s", "wishQuantity": %d}""".formatted(text, sources, items, wish, quantity);
    }

    private MockHttpServletResponse ask(String... script) throws Exception {
        model.says(script);
        return post("{\"conversationId\":\"%s\",\"message\":\"Eine Frage?\"}".formatted(conversation));
    }

    private MockHttpServletResponse post(UUID customer, String message) throws Exception {
        return post("{\"conversationId\":\"%s\",\"message\":\"%s\"}".formatted(customer, message));
    }

    private MockHttpServletResponse post(String body) throws Exception {
        var response = mvc.perform(MockMvcRequestBuilders.post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn()
                .getResponse();
        response.setCharacterEncoding("UTF-8");
        return response;
    }

    private MockHttpServletResponse confirm(String proposal) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post("/api/proposals/{id}/confirm", proposal))
                .andReturn()
                .getResponse();
    }

    private String basket() throws Exception {
        try (var client = HttpClient.newHttpClient()) {
            return client.send(
                            HttpRequest.newBuilder(workshop.url().resolve("/api/baskets/" + conversation))
                                    .build(),
                            HttpResponse.BodyHandlers.ofString())
                    .body();
        }
    }
}
