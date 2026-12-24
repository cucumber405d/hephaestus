package de.ibikus.appa.hephaestus.advisor.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.web.servlet.MockMvc;

/** Ollama is not there when the service starts; it comes later. */
@SpringBootTest(properties = "advisor.handbook.retry=200ms")
@AutoConfigureMockMvc
@Import({PostgresTestcontainers.class, HandbookStartIT.Away.class})
class HandbookStartIT {

    @TestConfiguration(proxyBeanMethods = false)
    static class Away {
        @Bean
        @Primary
        FakeEmbeddings fakeEmbeddings() {
            var embeddings = new FakeEmbeddings();
            embeddings.available = false;
            return embeddings;
        }
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    FakeEmbeddings embeddings;

    @Test
    void startsWithoutOllamaAndLoadsLater() throws Exception {
        mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
        mvc.perform(get("/api/handbook/search").param("q", "Rückgabe Frist"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.type").value("https://hephaestus.ibikus.de/problems/not-ready"));
        embeddings.available = true;
        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(
                                mvc.perform(get("/api/handbook/search").param("q", "Rückgabe Frist"))
                                        .andReturn()
                                        .getResponse()
                                        .getStatus())
                        .isEqualTo(200));
        mvc.perform(get("/api/handbook/search").param("q", "Rückgabe Frist"))
                .andExpect(jsonPath("$[0].id").value("rueckgabe#frist"));
    }
}
