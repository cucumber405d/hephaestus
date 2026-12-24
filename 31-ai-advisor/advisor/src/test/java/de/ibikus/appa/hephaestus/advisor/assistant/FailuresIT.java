package de.ibikus.appa.hephaestus.advisor.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** The real client of Ollama against a server that behaves badly. */
@SpringBootTest(
        properties = {"advisor.handbook.load=false", "spring.http.clients.read-timeout=2s", "advisor.limits.question=3s"
        })
@AutoConfigureMockMvc
@Import(PostgresTestcontainers.class)
class FailuresIT {

    private enum Mood {
        HANGS,
        FAILS,
        SLOW
    }

    private static volatile Mood mood = Mood.HANGS;
    private static final AtomicInteger CALLS = new AtomicInteger();
    private static HttpServer ollama;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @BeforeAll
    static void start() throws IOException {
        ollama = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        ollama.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        ollama.createContext("/", exchange -> {
            CALLS.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            try {
                Thread.sleep(mood == Mood.HANGS ? 20_000 : mood == Mood.SLOW ? 1_600 : 0);
            } catch (InterruptedException e) {
                return;
            }
            var body = """
                    {"model":"m","created_at":"2026-12-24T12:00:00Z","done":true,"done_reason":"stop",
                     "message":{"role":"assistant","content":"{\\"route\\":\\"HANDBOOK\\",\\"query\\":\\"x\\"}"},
                     "prompt_eval_count":5,"eval_count":5,"embeddings":[[0.1,0.2]]}""".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(mood == Mood.FAILS ? 500 : 200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        ollama.start();
    }

    @AfterAll
    static void stop() {
        ollama.stop(0);
    }

    @DynamicPropertySource
    static void url(DynamicPropertyRegistry registry) {
        registry.add(
                "spring.ai.ollama.base-url",
                () -> "http://localhost:" + ollama.getAddress().getPort());
    }

    @Test
    void hangingModelIs503AndNotAskedAgain() throws Exception {
        assertUnavailable(Mood.HANGS, Duration.ofSeconds(4));
        assertThat(CALLS).hasValue(1);
    }

    @Test
    void failingModelIs503AndNotAskedAgain() throws Exception {
        assertUnavailable(Mood.FAILS, Duration.ofSeconds(4));
        assertThat(CALLS).hasValue(1);
    }

    /** Every single call is fast enough, the question as a whole is not. */
    @Test
    void theDeadlineOfTheQuestionHoldsForAllCallsTogether() throws Exception {
        jdbc.sql("""
                        insert into section (id, model, page, page_hash, position, title, text, embedding)
                        values ('a#b', 'bge-m3', 'a', 'h', 0, 'A', 'B', '[0.1,0.2]')
                        """).update();
        assertUnavailable(Mood.SLOW, Duration.ofSeconds(4));
        assertThat(CALLS).hasValueGreaterThan(1);
    }

    private void assertUnavailable(Mood now, Duration limit) throws Exception {
        mood = now;
        CALLS.set(0);
        long start = System.nanoTime();
        var response = mvc.perform(MockMvcRequestBuilders.post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"conversationId\":\"%s\",\"message\":\"Frage\"}".formatted(UUID.randomUUID())))
                .andReturn()
                .getResponse();
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(503);
        assertThat(response.getContentAsString()).contains("model-unavailable");
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(limit);
    }
}
