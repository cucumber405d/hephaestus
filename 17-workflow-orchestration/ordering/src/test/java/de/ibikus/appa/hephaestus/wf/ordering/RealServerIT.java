package de.ibikus.appa.hephaestus.wf.ordering;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import de.ibikus.appa.hephaestus.wf.ordering.application.DigestSchedule;
import de.ibikus.appa.hephaestus.wf.ordering.workflow.DigestWorkflow;
import io.temporal.client.WorkflowClient;
import io.temporal.client.schedules.ScheduleClient;
import io.temporal.client.schedules.ScheduleClientOptions;
import io.temporal.client.schedules.ScheduleListDescription;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Ordering against a real Temporal server: the workflow, its activities, signals, queries and the Schedule over the
 * real protocol, with stub participants on their queues. The receipt durations are seconds-scale here.
 */
@SpringBootTest(
        properties = {
            "orders.rescue.enabled=false",
            "orders.receipt.reminder-after=1h",
            "orders.receipt.auto-close-after=2h"
        })
@AutoConfigureMockMvc
@Import({Containers.class, TemporalContainers.class})
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RealServerIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    WorkflowClient client;

    @Autowired
    DigestSchedule schedule;

    StubParticipants participants;

    @BeforeAll
    void participants() {
        participants = StubParticipants.start(client);
    }

    @AfterAll
    void stop() {
        participants.close();
    }

    @Test
    void orderRunsThroughRealServer() throws Exception {
        var id = place();

        eventually(() -> order(id), body -> "CONFIRMED".equals(JsonPath.read(body, "$.status")));

        List<String> entries = JsonPath.read(order(id), "$.history[*].entry");
        assertThat(entries)
                .containsExactly(
                        "order placed", "payment reserved", "stock reserved", "delivery scheduled", "order confirmed");
    }

    @Test
    void receiptSignalOverRest() throws Exception {
        var id = confirmed();

        mvc.perform(post("/api/orders/{id}/receipt", id)).andExpect(status().isAccepted());

        eventually(() -> order(id), body -> "RECEIVED".equals(JsonPath.read(body, "$.status")));
    }

    @Test
    void liveQueryOfClosedWorkflow() throws Exception {
        var id = confirmed();
        mvc.perform(post("/api/orders/{id}/receipt", id)).andExpect(status().isAccepted());
        eventually(() -> order(id), body -> "RECEIVED".equals(JsonPath.read(body, "$.status")));

        var live = mvc.perform(get("/api/orders/{id}/live", id))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat((String) JsonPath.read(live, "$.status")).isEqualTo("RECEIVED");
        assertThat((String) JsonPath.read(live, "$.step")).isEqualTo("done");
    }

    @Test
    void scheduleCreatedOnceAcrossRestarts() throws Exception {
        schedule.ensure();
        var again = schedule.ensure();

        assertThat(again).isFalse();
        var schedules = ScheduleClient.newInstance(
                client.getWorkflowServiceStubs(),
                ScheduleClientOptions.newBuilder()
                        .setNamespace(client.getOptions().getNamespace())
                        .build());
        // listing goes through visibility, which is eventually consistent
        eventually(() -> digestSchedules(schedules), count -> count >= 1);
        assertThat(digestSchedules(schedules)).isEqualTo(1);
    }

    private static long digestSchedules(ScheduleClient schedules) {
        try (var all = schedules.listSchedules()) {
            return all.map(ScheduleListDescription::getScheduleId)
                    .filter(DigestWorkflow.SCHEDULE_ID::equals)
                    .count();
        }
    }

    @Test
    void triggeredDigestWritesARow() throws Exception {
        int before = digests();

        mvc.perform(post("/admin/digests/trigger")).andExpect(status().isAccepted());

        eventually(this::digests, count -> count == before + 1);
    }

    private UUID confirmed() throws Exception {
        var id = place();
        eventually(() -> order(id), body -> "CONFIRMED".equals(JsonPath.read(body, "$.status")));
        return id;
    }

    private UUID place() throws Exception {
        var body = mvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId":"alice","lines":[{"sku":"ANVIL-01","quantity":1}]}"""))
                .andExpect(status().isAccepted())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return UUID.fromString(JsonPath.read(body, "$.id"));
    }

    private String order(UUID id) throws Exception {
        return mvc.perform(get("/api/orders/{id}", id))
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    private int digests() throws Exception {
        List<?> rows = JsonPath.read(
                mvc.perform(get("/admin/digests")).andReturn().getResponse().getContentAsString(), "$");
        return rows.size();
    }

    /** Polls up to 10 s; Temporal works asynchronously. */
    private static <T> void eventually(Callable<T> probe, Predicate<T> condition) throws Exception {
        var deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        T last = probe.call();
        while (!condition.test(last)) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("condition not reached in 10 s; last: " + last);
            }
            Thread.sleep(100);
            last = probe.call();
        }
    }
}
