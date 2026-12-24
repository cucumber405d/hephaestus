package de.ibikus.appa.hephaestus.polyglot.search.adapter.out.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import de.ibikus.appa.hephaestus.polyglot.search.OpenSearchTestcontainers;
import de.ibikus.appa.hephaestus.polyglot.search.application.port.out.ItemIndex;
import de.ibikus.appa.hephaestus.polyglot.search.application.service.IndexGenerations;
import de.ibikus.appa.hephaestus.polyglot.search.domain.Generation;
import de.ibikus.appa.hephaestus.polyglot.search.domain.IndexUnavailableException;
import de.ibikus.appa.hephaestus.polyglot.search.domain.ItemChange;
import de.ibikus.appa.hephaestus.polyglot.search.domain.ItemChecksum;
import de.ibikus.appa.hephaestus.polyglot.search.domain.SearchQuery;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.apache.kafka.clients.admin.NewTopic;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.web.client.RestClient;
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
    ProducerFactory<String, String> producers;

    @Autowired
    ItemIndex index;

    @Autowired
    IndexGenerations generations;

    @Value("${search.opensearch-url}")
    String openSearch;

    /** The first index of a new installation takes a moment; until then the search says 503. */
    @BeforeEach
    void untilThereIsAnIndex() {
        await().atMost(Duration.ofSeconds(60))
                .untilAsserted(() -> assertThat(index.live()).isPresent());
    }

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

    @Test
    @Order(2)
    void rebuildKeepsAnsweringAndLosesNothing() throws Exception {
        var expected = new TreeMap<String, Integer>();
        for (int i = 0; i < 3_000; i++) {
            expected.put(UUID.randomUUID().toString(), 1);
        }
        expected.forEach((id, version) -> send(id, "Nagel", version));
        await().atMost(Duration.ofSeconds(60))
                .untilAsserted(() -> assertThat(index.checksum()).isEqualTo(checksum(expected)));
        var old = generations.current().index();

        var next = generations.rebuild().index();
        // Changes and new items while the new index is being built, and a reader who must never see it half full
        var changed = List.copyOf(expected.keySet()).subList(0, 200);
        while (!generations.current().equals(new Generation(next, Generation.State.LIVE, 0L))) {
            for (var id : changed.subList(0, 10)) {
                send(id, "Nagel", expected.merge(id, 1, Integer::sum));
            }
            var late = UUID.randomUUID().toString();
            expected.put(late, 1);
            send(late, "Nagel", 1);
            assertThat(found("Nagel")).isGreaterThanOrEqualTo(3_000);
            Thread.sleep(50);
        }

        assertThat(next).isNotEqualTo(old);
        assertThat(index.live()).contains(next);
        await().atMost(Duration.ofSeconds(20))
                .untilAsserted(() -> assertThat(index.checksum()).isEqualTo(checksum(expected)));
        await().atMost(Duration.ofSeconds(20))
                .untilAsserted(() -> assertThatThrownBy(
                                () -> index.apply(old, List.of(new ItemChange.Delete(UUID.randomUUID()))))
                        .as("the old generation is deleted")
                        .isInstanceOf(IndexUnavailableException.class));
    }

    @Test
    @Order(3)
    void deletedIndexIsNotCreatedSilentlyAndComesBackByARebuild(CapturedOutput output) {
        var before = index.checksum();
        var lost = generations.current().index();
        deleteIndex(lost);

        assertThatThrownBy(() -> found("Nagel")).isInstanceOf(IndexUnavailableException.class);
        send(UUID.fromString("00000000-0000-7000-8000-000000000000").toString(), "Nagel", 1);
        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(() -> assertThat(output).contains("The projection stands still"));
        assertThat(index.live()).isEmpty();

        generations.rebuild();

        await().atMost(Duration.ofSeconds(60))
                .untilAsserted(() -> assertThat(generations.current().state()).isEqualTo(Generation.State.LIVE));
        assertThat(index.checksum().split(":")[0]).isEqualTo(Long.toString(Long.parseLong(before.split(":")[0]) + 1));
    }

    /** A transaction ends with a marker: an offset without a record. A cleaned tombstone leaves the same gap. */
    @Test
    @Order(4)
    void offsetsWithoutARecordAtTheEndDoNotHoldUpARebuild() {
        var id = UUID.randomUUID().toString();
        var transactional = new DefaultKafkaProducerFactory<String, String>(producers.getConfigurationProperties());
        transactional.setTransactionIdPrefix("gap-");
        try {
            new KafkaTemplate<>(transactional)
                    .executeInTransaction(template -> template.send(TOPIC, id, row(id, "Esse", 1)));
        } finally {
            transactional.destroy();
        }

        var next = generations.rebuild().index();

        await().atMost(Duration.ofSeconds(60))
                .untilAsserted(() ->
                        assertThat(generations.current()).isEqualTo(new Generation(next, Generation.State.LIVE, 0L)));
        assertThat(found("Esse")).isEqualTo(1);
    }

    /** The last test: afterwards the projection stands still for good. */
    @Test
    @Order(5)
    void standsStillLoudlyAtARecordItCannotRead(CapturedOutput output) {
        var id = UUID.randomUUID().toString();

        kafka.send(TOPIC, id, "null");
        send(UUID.randomUUID().toString(), "Schleifstein", 1);

        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(() -> assertThat(output).contains("The projection stands still", "attempt 2", id));
        assertThat(found("Schleifstein")).isZero();
    }

    private void send(String id, String name, int version) {
        kafka.send(TOPIC, id, row(id, name, version));
    }

    private static String row(String id, String name, int version) {
        return """
                {"id": "%s", "name": "%s", "description": null, "category": "TOOLS", "price_amount": "50.00",
                 "price_currency": "EUR", "version": %d}""".formatted(id, name, version);
    }

    private static String checksum(Map<String, Integer> versions) {
        var checksum = new ItemChecksum();
        versions.forEach((id, version) -> checksum.add(UUID.fromString(id), version));
        return checksum.value();
    }

    private void deleteIndex(String name) {
        RestClient.create(openSearch).delete().uri("/" + name).retrieve().toBodilessEntity();
    }

    private long found(String text) {
        return index.search(new SearchQuery(text, null, 10)).total();
    }
}
