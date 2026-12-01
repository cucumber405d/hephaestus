package de.ibikus.appa.hephaestus.wf.ordering.adapter.in.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import de.ibikus.appa.hephaestus.wf.ordering.Containers;
import de.ibikus.appa.hephaestus.wf.ordering.application.OrderFlows;
import de.ibikus.appa.hephaestus.wf.ordering.application.OrderService;
import de.ibikus.appa.hephaestus.wf.ordering.domain.Status;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** The REST API on a real database; Temporal is replaced by a mock of the {@link OrderFlows} port. */
@SpringBootTest(
        properties = {
            "spring.temporal.test-server.enabled=true",
            "orders.rescue.enabled=false",
            "orders.digest.schedule-at-startup=false"
        })
@AutoConfigureMockMvc
@Import(Containers.class)
class OrdersControllerIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    OrderService service;

    @MockitoBean
    OrderFlows flows;

    @Test
    void placeReturns202AndStartsWorkflowOnce() throws Exception {
        var key = UUID.randomUUID().toString();
        var first = place("alice", "ANVIL-01", 2, key)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.amount").value(240.00))
                .andReturn();
        var again = place("alice", "ANVIL-01", 2, key)
                .andExpect(status().isAccepted())
                .andReturn();

        String id = JsonPath.read(first.getResponse().getContentAsString(), "$.id");
        String repeated = JsonPath.read(again.getResponse().getContentAsString(), "$.id");
        org.assertj.core.api.Assertions.assertThat(repeated).isEqualTo(id);
        verify(flows, times(1)).start(eq(UUID.fromString(id)), eq("alice"), any(), any());
    }

    @Test
    void sameIdempotencyKeyInParallelIsOneOrder() throws Exception {
        var key = UUID.randomUUID().toString();
        var ids = new java.util.concurrent.ConcurrentLinkedQueue<String>();
        try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var calls = new java.util.ArrayList<java.util.concurrent.Future<?>>();
            for (int i = 0; i < 10; i++) {
                calls.add(pool.submit(() -> {
                    var result = place("bob", "TONGS-01", 1, key)
                            .andExpect(status().isAccepted())
                            .andReturn();
                    ids.add(JsonPath.read(result.getResponse().getContentAsString(), "$.id"));
                    return null;
                }));
            }
            for (var call : calls) {
                call.get();
            }
        }

        org.assertj.core.api.Assertions.assertThat(ids).hasSize(10);
        org.assertj.core.api.Assertions.assertThat(java.util.Set.copyOf(ids)).hasSize(1);
        verify(flows, times(1)).start(eq(UUID.fromString(ids.peek())), any(), any(), any());
    }

    @Test
    void differentKeysAreDifferentOrders() throws Exception {
        var first = place("alice", "ANVIL-01", 1, UUID.randomUUID().toString()).andReturn();
        var second = place("alice", "ANVIL-01", 1, UUID.randomUUID().toString()).andReturn();

        String a = JsonPath.read(first.getResponse().getContentAsString(), "$.id");
        String b = JsonPath.read(second.getResponse().getContentAsString(), "$.id");
        org.assertj.core.api.Assertions.assertThat(a).isNotEqualTo(b);
        verify(flows).start(eq(UUID.fromString(a)), any(), any(), any());
        verify(flows).start(eq(UUID.fromString(b)), any(), any(), any());
    }

    @Test
    void unknownSkuIs400AndStartsNothing() throws Exception {
        place("alice", "SWORD-99", 1, null).andExpect(status().isBadRequest());

        verify(flows, never()).start(any(), any(), any(), any());
    }

    @Test
    void quantityBelowOneIs400() throws Exception {
        place("alice", "ANVIL-01", 0, null).andExpect(status().isBadRequest());
    }

    @Test
    void getUnknownIs404() throws Exception {
        mvc.perform(get("/api/orders/{id}", UUID.randomUUID())).andExpect(status().isNotFound());
    }

    @Test
    void historyIsReturnedInOrder() throws Exception {
        var id = placed();
        service.record(id, Status.PENDING, "payment reserved");
        service.record(id, Status.PENDING, "stock reserved");
        service.record(id, Status.CONFIRMED, "order confirmed");

        mvc.perform(get("/api/orders/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.history[*].entry")
                        .value(org.hamcrest.Matchers.contains(
                                "order placed", "payment reserved", "stock reserved", "order confirmed")));
    }

    @Test
    void receiptBeforeConfirmedIs409() throws Exception {
        var id = placed();

        mvc.perform(post("/api/orders/{id}/receipt", id)).andExpect(status().isConflict());
        verify(flows, never()).confirmReceipt(any());
    }

    @Test
    void cancelOnFinishedOrderIs409() throws Exception {
        var id = placed();
        service.record(id, Status.REJECTED, "credit limit exceeded");

        cancel(id).andExpect(status().isConflict());
        verify(flows, never()).cancel(any(), any());
    }

    @Test
    void cancelTwiceSecondIs409() throws Exception {
        var id = placed();

        cancel(id).andExpect(status().isAccepted());
        cancel(id).andExpect(status().isConflict());
        // the workflow decides each cancel (it refuses the second: OrderWorkflowTest.secondCancelUpdateIsRefused);
        // with the flows mocked here, the database mark refuses it
        verify(flows, times(2)).cancel(argThat(order -> order.id().equals(id)), eq("customer"));
    }

    /** The reason ends up in varchar(200) columns: a longer one would make the workflow's last write fail forever. */
    @Test
    void cancelWithReasonOver150CharsIs400() throws Exception {
        var id = placed();

        mvc.perform(post("/api/orders/{id}/cancel", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"%s\"}".formatted("x".repeat(151))))
                .andExpect(status().isBadRequest());
        verify(flows, never()).cancel(any(), any());
    }

    @Test
    void liveOfUnknownIs404() throws Exception {
        var id = placed();
        when(flows.live(id)).thenReturn(Optional.empty());

        mvc.perform(get("/api/orders/{id}/live", id)).andExpect(status().isNotFound());
        mvc.perform(get("/api/orders/{id}/live", UUID.randomUUID())).andExpect(status().isNotFound());
    }

    private org.springframework.test.web.servlet.ResultActions place(
            String customer, String sku, int quantity, String key) throws Exception {
        var request = post("/api/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerId":"%s","lines":[{"sku":"%s","quantity":%d}]}""".formatted(customer, sku, quantity));
        if (key != null) {
            request.header("Idempotency-Key", key);
        }
        return mvc.perform(request);
    }

    private UUID placed() throws Exception {
        var result = place("alice", "HAMMER-01", 1, null)
                .andExpect(status().isAccepted())
                .andReturn();
        return UUID.fromString(JsonPath.read(result.getResponse().getContentAsString(), "$.id"));
    }

    private org.springframework.test.web.servlet.ResultActions cancel(UUID id) throws Exception {
        return mvc.perform(post("/api/orders/{id}/cancel", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"));
    }
}
