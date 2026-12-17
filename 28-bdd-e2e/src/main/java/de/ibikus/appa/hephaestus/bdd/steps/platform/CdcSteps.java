package de.ibikus.appa.hephaestus.bdd.steps.platform;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.bdd.steps.compose.ComposeSteps;
import de.ibikus.appa.hephaestus.bdd.steps.domain.CustomOrderSteps;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 15 and 16: what reached Kafka — the Debezium connector of 15 and its offsets, the records per order on a topic
 * (read with the console consumer inside the Kafka container), and the outbox table after its cleanup.
 */
public class CdcSteps {

    private static final String CONNECT = System.getProperty("bdd.url.connect", "http://localhost:18083");

    private final ComposeSteps compose;
    private final CustomOrderSteps orders;

    public CdcSteps(ComposeSteps compose, CustomOrderSteps orders) {
        this.compose = compose;
        this.orders = orders;
    }

    @Then("the connector {string} runs its task")
    public void connectorRunning(String connector) {
        String status = RestAssured.get(CONNECT + "/connectors/" + connector + "/status")
                .asString();
        assertThat(status).as("status of %s", connector).contains("\"tasks\":[{\"id\":0,\"state\":\"RUNNING\"");
    }

    @Then("Kafka Connect flushes offsets every {int} ms")
    public void flushInterval(int millis) {
        String properties =
                compose.exec("connect", "sh", "-c", "cat $KAFKA_HOME/config/connect-distributed.properties");
        String flush = properties
                .lines()
                .filter(l -> l.startsWith("offset.flush.interval.ms="))
                .map(l -> l.substring(l.indexOf('=') + 1).strip())
                .findFirst()
                .orElse("(not set)");
        assertThat(flush).as("offset.flush.interval.ms as Connect got it").isEqualTo(Integer.toString(millis));
    }

    @When("{int} seconds pass")
    public void secondsPass(int seconds) throws InterruptedException {
        Thread.sleep(Duration.ofSeconds(seconds));
    }

    @Then("each custom order of this scenario has exactly one record on {string}")
    public void oneRecordEach(String topic) {
        List<String> keys = compose.exec(
                        "kafka",
                        "/opt/kafka/bin/kafka-console-consumer.sh",
                        "--bootstrap-server",
                        "localhost:9092",
                        "--topic",
                        topic,
                        "--from-beginning",
                        "--timeout-ms",
                        "30000",
                        "--property",
                        "print.key=true",
                        "--property",
                        "print.value=false")
                .lines()
                .map(l -> l.split("\t", 2)[0].strip())
                .filter(k -> k.matches("[0-9a-f-]{36}"))
                .toList();
        assertThat(keys).as("order keys read from %s", topic).isNotEmpty();
        Map<String, Long> counts =
                keys.stream().collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
        for (String order : orders.customOrders()) {
            assertThat(counts.getOrDefault(order, 0L))
                    .as(
                            "records of order %s on %s (no duplicate, no tombstone); %d keys read",
                            order, topic, keys.size())
                    .isEqualTo(1L);
        }
    }

    @Then("the outbox table of ordering is empty")
    public void outboxEmpty() {
        String count = compose.exec(
                        "postgres-ordering",
                        "psql",
                        "-U",
                        "ordering",
                        "-d",
                        "ordering",
                        "-Atc",
                        "select count(*) from ordering.outbox")
                .strip();
        assertThat(count)
                .as("rows in ordering.outbox (cleaned up, or never written by the relay)")
                .isEqualTo("0");
    }
}
