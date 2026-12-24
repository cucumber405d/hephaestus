package de.ibikus.appa.hephaestus.polyglot.search.adapter.in.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import de.ibikus.appa.hephaestus.polyglot.search.OpenSearchTestcontainers;
import de.ibikus.appa.hephaestus.polyglot.search.application.port.out.ItemIndex;
import de.ibikus.appa.hephaestus.polyglot.search.domain.SearchQuery;
import java.time.Duration;
import java.util.UUID;
import org.apache.kafka.clients.admin.NewTopic;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.testcontainers.kafka.KafkaContainer;

/** From the topic to the search, with real Kafka and OpenSearch; Debezium itself joins in scripts/e2e.sh. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Import({OpenSearchTestcontainers.class, ItemProjectionIT.Kafka.class})
@ExtendWith(OutputCaptureExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ItemProjectionIT {

    private static final String TOPIC = "catalog.public.item";

    @TestConfiguration(proxyBeanMethods = false)
    static class Kafka {

        @Bean
        @ServiceConnection
        KafkaContainer kafkaContainer() {
            return new KafkaContainer("apache/kafka:4.2.2");
        }

        @Bean
        NewTopic items() {
            return TopicBuilder.name(TOPIC).partitions(1).replicas(1).compact().build();
        }
    }

    @Autowired
    KafkaTemplate<String, String> kafka;

    @Autowired
    ItemIndex index;

    @Test
    @Order(1)
    void followsTheTopic() {
        var id = UUID.randomUUID().toString();
        send(id, "Amboss", 1);
        await().atMost(Duration.ofSeconds(60))
                .untilAsserted(() -> assertThat(found("Amboss")).isEqualTo(1));

        send(id, "Blasebalg", 2);
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            assertThat(found("Blasebalg")).isEqualTo(1);
            assertThat(found("Amboss")).isZero();
        });

        kafka.send(TOPIC, id, null);
        await().atMost(Duration.ofSeconds(20))
                .untilAsserted(() -> assertThat(found("Blasebalg")).isZero());
    }

    /** The last test: afterwards the projection stands still for good. */
    @Test
    @Order(2)
    void standsStillLoudlyAtARecordItCannotRead(CapturedOutput output) {
        var id = UUID.randomUUID().toString();

        kafka.send(TOPIC, id, "null");
        send(UUID.randomUUID().toString(), "Schleifstein", 1);

        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(() -> assertThat(output).contains("The projection stands still", "attempt 2", id));
        assertThat(found("Schleifstein")).isZero();
    }

    private void send(String id, String name, int version) {
        kafka.send(TOPIC, id, """
                {"id": "%s", "name": "%s", "description": null, "category": "TOOLS", "price_amount": "50.00",
                 "price_currency": "EUR", "version": %d}""".formatted(id, name, version));
    }

    private long found(String text) {
        return index.search(new SearchQuery(text, null, 10)).total();
    }
}
