package de.ibikus.appa.hephaestus.advisor.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** Memory, budget and feedback; each question here is off topic, one call of 110 tokens. */
@SpringBootTest(
        properties = {
            "advisor.handbook.load=false",
            "advisor.limits.tokens-per-conversation=440",
            "advisor.limits.tokens-per-day=5000"
        })
@AutoConfigureMockMvc
@Import({PostgresTestcontainers.class, ConversationIT.Fakes.class})
class ConversationIT {

    @TestConfiguration(proxyBeanMethods = false)
    static class Fakes {
        @Bean
        @Primary
        ScriptedChatModel scriptedChatModel() {
            return new ScriptedChatModel();
        }
    }

    private static final String OFF_TOPIC = "{\"route\": \"OTHER\", \"query\": \"x\"}";

    @Autowired
    MockMvc mvc;

    @Autowired
    ScriptedChatModel model;

    @Autowired
    JdbcClient jdbc;

    private final UUID conversation = UUID.randomUUID();

    @BeforeEach
    void empty() {
        jdbc.sql("truncate token_usage").update();
        model.reset();
    }

    @Test
    void theNextQuestionSeesTheConversation() throws Exception {
        ask("Wie wird das Wetter?", OFF_TOPIC);
        ask("Und morgen?", OFF_TOPIC);
        assertThat(model.user(1))
                .contains("Kunde: Wie wird das Wetter?", "Assistent: Dazu", "<frage>Und morgen?</frage>");
    }

    @Test
    void oldMessagesAreSummarised() throws Exception {
        ask("Erste Frage", OFF_TOPIC);
        ask("Zweite Frage", OFF_TOPIC);
        ask("Dritte Frage", OFF_TOPIC);
        model.says(OFF_TOPIC, "Der Kunde fragte nach dem Wetter.");
        ask("Vierte Frage");
        await().atMost(Duration.ofSeconds(5)).until(() -> model.prompts.size() == 5 && spent() == 550);
        assertThat(model.system(4)).startsWith("Aufgabe: SUMMARY\n");
        assertThat(model.user(4)).contains("Erste Frage").doesNotContain("Zweite Frage");
        assertThat(jdbc.sql("select summary from conversation where id = :id")
                        .param("id", conversation)
                        .query(String.class)
                        .single())
                .isEqualTo("Der Kunde fragte nach dem Wetter.");

        jdbc.sql("truncate token_usage").update();
        model.says(OFF_TOPIC, "Noch kürzer.");
        ask("Fünfte Frage");
        assertThat(model.user(5))
                .contains("Bisher: Der Kunde fragte", "Zweite Frage")
                .doesNotContain("Erste Frage");
    }

    @Test
    void summaryFailureDoesNotLoseTheAnswer() throws Exception {
        for (int i = 0; i < 4; i++) {
            // the fourth needs a summary, and the script has none
            assertThat(ask("Frage " + i, OFF_TOPIC).getStatus()).isEqualTo(200);
        }
        jdbc.sql("truncate token_usage").update();
        await().atMost(Duration.ofSeconds(5)).until(() -> model.prompts.size() == 5);
        ask("Letzte", OFF_TOPIC);
        assertThat(model.user(5)).contains("Frage 0", "Frage 3");
    }

    @Test
    void conversationOverBudgetIs429AndModelIsNotCalled() throws Exception {
        for (int i = 0; i < 4; i++) {
            ask("Frage", OFF_TOPIC);
        }
        await().atMost(Duration.ofSeconds(5)).until(() -> model.prompts.size() == 5);
        var refused = ask("Noch eine");
        assertThat(refused.getStatus()).isEqualTo(429);
        assertThat(refused.getContentAsString()).contains("budget-exhausted", "new one");
        assertThat(refused.getHeader("Retry-After")).isNull();
        assertThat(model.prompts).hasSize(5);
    }

    @Test
    void dayOverBudgetIs429UntilMidnight() throws Exception {
        jdbc.sql("insert into token_usage values (now() - interval '1 day', :other, 9000)")
                .param("other", UUID.randomUUID())
                .update();
        assertThat(ask("Gestern zählt nicht", OFF_TOPIC).getStatus()).isEqualTo(200);
        jdbc.sql("insert into token_usage values (now(), :other, 5000)")
                .param("other", UUID.randomUUID())
                .update();
        var refused = ask("Frage");
        assertThat(refused.getStatus()).isEqualTo(429);
        assertThat(Integer.parseInt(refused.getHeader("Retry-After"))).isBetween(0, 86_400);
    }

    @Test
    void parallelQuestionsAreAllCounted() throws Exception {
        model.says(Collections.nCopies(20, OFF_TOPIC).toArray(String[]::new));
        Callable<Integer> question = () -> post(UUID.randomUUID(), "Frage").getStatus();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (var status : pool.invokeAll(Collections.nCopies(20, question))) {
                assertThat(status.get()).isEqualTo(200);
            }
        }
        assertThat(spent()).isEqualTo(20 * 110);
    }

    @Test
    void feedbackIsKeptWithTheAnswer() throws Exception {
        var id = JsonPath.<String>read(ask("Frage", OFF_TOPIC).getContentAsString(), "$.answerId");
        assertThat(rate(id, "{\"helpful\": true}")).isEqualTo(204);
        assertThat(rate(id, "{\"helpful\": false, \"comment\": \"Unhöflich\"}")).isEqualTo(204);
        assertThat(jdbc.sql(
                                "select a.model || ' ' || f.helpful || ' ' || f.comment from feedback f join answer a on a.id = f.answer_id where a.id = :id")
                        .param("id", UUID.fromString(id))
                        .query(String.class)
                        .single())
                .endsWith("false Unhöflich");
        assertThat(rate(id, "{\"comment\": \"?\"}")).isEqualTo(400);
        assertThat(rate(UUID.randomUUID().toString(), "{\"helpful\": true}")).isEqualTo(404);
    }

    private long spent() {
        return jdbc.sql("select coalesce(sum(tokens), 0) from token_usage")
                .query(Long.class)
                .single();
    }

    private int rate(String answer, String body) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post("/api/answers/{id}/feedback", answer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    private MockHttpServletResponse ask(String message, String... script) throws Exception {
        model.says(script);
        return post(conversation, message);
    }

    private MockHttpServletResponse post(UUID id, String message) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"conversationId\":\"%s\",\"message\":\"%s\"}".formatted(id, message)))
                .andReturn()
                .getResponse();
    }
}
