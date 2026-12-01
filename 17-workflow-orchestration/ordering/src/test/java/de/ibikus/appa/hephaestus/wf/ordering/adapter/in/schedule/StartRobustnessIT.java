package de.ibikus.appa.hephaestus.wf.ordering.adapter.in.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import de.ibikus.appa.hephaestus.wf.ordering.Containers;
import de.ibikus.appa.hephaestus.wf.ordering.StubParticipants;
import de.ibikus.appa.hephaestus.wf.ordering.application.OrderFlows;
import de.ibikus.appa.hephaestus.wf.ordering.application.OrderService;
import de.ibikus.appa.hephaestus.wf.ordering.application.OrderStateConflict;
import de.ibikus.appa.hephaestus.wf.ordering.domain.OrderLine;
import de.ibikus.appa.hephaestus.wf.ordering.domain.Status;
import de.ibikus.appa.hephaestus.wf.ordering.workflow.OrderWorkflow;
import io.temporal.client.WorkflowClient;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * Starting the workflow is the fragile moment: the order row is committed, the start call may fail. The rescuer
 * starts what is missing; a duplicate start is rejected by the server and swallowed. Runs on the in-memory Temporal
 * server; without participant workers the workflows simply wait at the payment step.
 */
@SpringBootTest(
        properties = {
            "spring.temporal.test-server.enabled=true",
            "orders.rescue.enabled=false",
            "orders.digest.schedule-at-startup=false"
        })
@Import(Containers.class)
class StartRobustnessIT {

    @Autowired
    OrderService service;

    @Autowired
    WorkflowClient client;

    @MockitoSpyBean
    OrderFlows flows;

    @Test
    void startFailureIsRescued() {
        doThrow(new IllegalStateException("temporal unavailable (test)"))
                .doCallRealMethod()
                .when(flows)
                .start(any(), any(), any(), any());

        var order = service.place("alice", List.of(new OrderLine("HAMMER-01", 1)), null);
        assertThat(service.find(order.id()).status()).isEqualTo(Status.PENDING);

        service.rescue(Duration.ZERO);

        verify(flows, times(2)).start(eq(order.id()), any(), any(), any());
        assertThat(runId(order.id())).isNotBlank();
    }

    @Test
    void rescuerStartingARunningWorkflowIsHarmless() {
        var order = service.place("alice", List.of(new OrderLine("HAMMER-01", 1)), null);
        var before = runId(order.id());

        service.rescue(Duration.ZERO);
        service.rescue(Duration.ZERO);

        assertThat(runId(order.id())).isEqualTo(before);
        doCallRealMethod().when(flows).live(any());
        assertThat(flows.live(order.id()))
                .hasValueSatisfying(live -> assertThat(live.status()).isEqualTo("PENDING"));
    }

    /** Temporal was down when the order came in: a cancel must still reach it, not wait for the rescuer's saga. */
    @Test
    void cancelOfOrderWithoutWorkflowEndsCancelled() throws InterruptedException {
        doThrow(new IllegalStateException("temporal unavailable (test)"))
                .when(flows)
                .start(any(), any(), any(), any());
        var order = service.place("alice", List.of(new OrderLine("HAMMER-01", 1)), null);

        // participants up: should the signal reach the saga after its first step began, refund needs a worker
        try (var participants = StubParticipants.start(client)) {
            service.cancel(order.id(), "changed my mind");

            eventually(() -> service.find(order.id()).status() == Status.CANCELLED);
        }
        assertThat(service.find(order.id()).reason()).isEqualTo("cancelled: changed my mind");
    }

    /**
     * The database follows the workflow through an activity, so it can still say PENDING when the workflow is
     * already CONFIRMED: the cancel must be refused by the workflow itself, not accepted and then ignored.
     */
    @Test
    void cancelWhileTheDatabaseLagsBehindIsRefused() throws InterruptedException {
        try (var participants = StubParticipants.start(client)) {
            var order = service.place("alice", List.of(new OrderLine("HAMMER-01", 1)), null);
            eventually(() -> service.find(order.id()).status() == Status.CONFIRMED);
            service.record(order.id(), Status.PENDING, "lagging (test)");

            assertThatThrownBy(() -> service.cancel(order.id(), "too late")).isInstanceOf(OrderStateConflict.class);
            doCallRealMethod().when(flows).live(any());
            assertThat(flows.live(order.id()))
                    .hasValueSatisfying(live -> assertThat(live.status()).isEqualTo("CONFIRMED"));
        }
    }

    private static void eventually(java.util.function.BooleanSupplier condition) throws InterruptedException {
        var deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("condition not reached in 15 s");
            }
            Thread.sleep(100);
        }
    }

    private String runId(java.util.UUID orderId) {
        return client.fetchHistory(OrderWorkflow.id(orderId))
                .getWorkflowExecution()
                .getRunId();
    }
}
