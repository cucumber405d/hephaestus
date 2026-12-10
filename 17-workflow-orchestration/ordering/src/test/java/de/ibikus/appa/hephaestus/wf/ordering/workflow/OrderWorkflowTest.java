package de.ibikus.appa.hephaestus.wf.ordering.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.withSettings;

import de.ibikus.appa.hephaestus.wf.ordering.workflow.participants.DeliveryActivities;
import de.ibikus.appa.hephaestus.wf.ordering.workflow.participants.InventoryActivities;
import de.ibikus.appa.hephaestus.wf.ordering.workflow.participants.Line;
import de.ibikus.appa.hephaestus.wf.ordering.workflow.participants.PaymentActivities;
import io.temporal.client.WorkflowClient;
import io.temporal.client.WorkflowOptions;
import io.temporal.client.WorkflowStub;
import io.temporal.client.WorkflowUpdateException;
import io.temporal.failure.ApplicationFailure;
import io.temporal.testing.TestWorkflowEnvironment;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The order workflow on Temporal's in-memory test server with time skipping: 7 and 14 days pass in milliseconds while
 * the test waits for a result. Participants are mocks on their task queues; Ordering's activities record what happened.
 */
class OrderWorkflowTest {

    static final Duration REMINDER = Duration.ofDays(7);
    static final Duration CLOSE = Duration.ofDays(14);

    TestWorkflowEnvironment env;
    WorkflowClient client;
    PaymentActivities payment = mock(PaymentActivities.class, withSettings().withoutAnnotations());
    InventoryActivities inventory =
            mock(InventoryActivities.class, withSettings().withoutAnnotations());
    DeliveryActivities delivery = mock(DeliveryActivities.class, withSettings().withoutAnnotations());
    RecordingOrdering ordering = new RecordingOrdering();
    CountDownLatch gate = new CountDownLatch(1);
    UUID orderId = UUID.randomUUID();

    @BeforeEach
    void start() {
        env = TestWorkflowEnvironment.newInstance();
        var orderingWorker = env.newWorker(OrderWorkflow.TASK_QUEUE);
        orderingWorker.registerWorkflowImplementationTypes(OrderWorkflowImpl.class);
        orderingWorker.registerActivitiesImplementations(ordering);
        env.newWorker("payment").registerActivitiesImplementations(payment);
        env.newWorker("inventory").registerActivitiesImplementations(inventory);
        env.newWorker("delivery").registerActivitiesImplementations(delivery);
        env.start();
        client = env.getWorkflowClient();
    }

    @AfterEach
    void stop() {
        gate.countDown();
        env.close();
    }

    @Test
    void happyPathConfirms() {
        var order = place();

        await(order, s -> ordering.entries().size() == 4);

        assertThat(order.live().status()).isEqualTo("CONFIRMED");
        assertThat(ordering.entries())
                .containsExactly("payment reserved", "stock reserved", "delivery scheduled", "order confirmed");
    }

    @Test
    void paymentDeclinedRejectsWithoutCompensation() {
        doThrow(ApplicationFailure.newNonRetryableFailure("credit limit exceeded", PaymentActivities.DECLINED))
                .when(payment)
                .reserve(any());

        var outcome = result(place());

        assertThat(outcome).isEqualTo(new OrderOutcome("REJECTED", "credit limit exceeded"));
        verify(payment, never()).refund(any());
        verify(inventory, never()).reserve(any());
        assertThat(ordering.entries())
                .containsExactly("payment declined: credit limit exceeded", "credit limit exceeded");
    }

    @Test
    void stockUnavailableRefunds() {
        doThrow(ApplicationFailure.newNonRetryableFailure("out of stock: TONGS-01", InventoryActivities.UNAVAILABLE))
                .when(inventory)
                .reserve(any());

        var outcome = result(place());

        assertThat(outcome).isEqualTo(new OrderOutcome("REJECTED", "out of stock: TONGS-01"));
        verify(payment).refund(any());
        verify(inventory, never()).release(any());
    }

    @Test
    void deliveryFailedReleasesAndRefunds() {
        doThrow(ApplicationFailure.newNonRetryableFailure("no courier in the region", DeliveryActivities.FAILED))
                .when(delivery)
                .schedule(any());

        var outcome = result(place());

        assertThat(outcome).isEqualTo(new OrderOutcome("REJECTED", "no courier in the region"));
        verify(delivery, never()).cancel(any());
        var order = inOrder(inventory, payment);
        order.verify(inventory).release(any());
        order.verify(payment).refund(any());
    }

    @Test
    void deliveryTimeoutCompensates() {
        doThrow(new IllegalStateException("courier service down"))
                .when(delivery)
                .schedule(any());

        var outcome = result(place());

        assertThat(outcome).isEqualTo(new OrderOutcome("REJECTED", "timeout at step delivery"));
        verify(delivery).cancel(any());
        verify(inventory).release(any());
        verify(payment).refund(any());
        assertThat(ordering.entries()).contains("timeout at step delivery");
    }

    @Test
    void transientPaymentFailureIsRetried() {
        var calls = new AtomicInteger();
        doAnswer(invocation -> {
                    if (calls.incrementAndGet() <= 2) {
                        throw new IllegalStateException("transient failure");
                    }
                    return null;
                })
                .when(payment)
                .reserve(any());
        var order = place();

        await(order, s -> "CONFIRMED".equals(s.status()));

        assertThat(calls).hasValue(3);
    }

    @Test
    void compensationRetriedUntilItSucceeds() {
        doThrow(ApplicationFailure.newNonRetryableFailure("out of stock: TONGS-01", InventoryActivities.UNAVAILABLE))
                .when(inventory)
                .reserve(any());
        var refunds = new AtomicInteger();
        doAnswer(invocation -> {
                    if (refunds.incrementAndGet() <= 3) {
                        throw new IllegalStateException("payment worker down");
                    }
                    return null;
                })
                .when(payment)
                .refund(any());

        var outcome = result(place());

        assertThat(outcome.status()).isEqualTo("REJECTED");
        assertThat(refunds).hasValue(4);
        verify(payment, times(4)).refund(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"payment", "inventory", "delivery"})
    void cancelAtEachStepCompensatesStepsDoneAndInFlight(String step) {
        block(step);
        var order = place();
        await(order, s -> step.equals(s.step()));

        order.cancel("customer");
        var outcome = result(order);

        assertThat(outcome).isEqualTo(new OrderOutcome("CANCELLED", "cancelled: customer"));
        verify(payment).refund(any());
        verify(inventory, "payment".equals(step) ? never() : times(1)).release(any());
        verify(delivery, "delivery".equals(step) ? times(1) : never()).cancel(any());
    }

    @Test
    void receiptInTimeEndsReceived() {
        var order = place();
        await(order, s -> "CONFIRMED".equals(s.status()));
        env.sleep(Duration.ofDays(3));

        order.confirmReceipt();

        assertThat(result(order)).isEqualTo(new OrderOutcome("RECEIVED", null));
        assertThat(ordering.reminders()).isEmpty();
    }

    @Test
    void noReceiptRemindsAtSevenDays() {
        var order = place();
        await(order, s -> "CONFIRMED".equals(s.status()));

        env.sleep(REMINDER.plusHours(1));
        await(order, s -> s.reminders() == 1);
        assertThat(ordering.reminders()).containsExactly(1);
        assertThat(order.live().status()).isEqualTo("CONFIRMED");

        env.sleep(Duration.ofDays(2));
        order.confirmReceipt();
        assertThat(result(order).status()).isEqualTo("RECEIVED");
        assertThat(ordering.reminders()).containsExactly(1);
    }

    @Test
    void noReceiptClosesAtFourteenDays() {
        var outcome = result(place());

        assertThat(outcome).isEqualTo(new OrderOutcome("CLOSED", null));
        assertThat(ordering.reminders()).containsExactly(1, 2);
        assertThat(ordering.entries()).last().isEqualTo("closed without receipt");
    }

    @Test
    void v2RemindsTwice() {
        var order = place();
        await(order, s -> "CONFIRMED".equals(s.status()));

        env.sleep(REMINDER.plusHours(1));
        await(order, s -> s.reminders() == 1);
        env.sleep(Duration.ofDays(3).plusHours(12));
        await(order, s -> s.reminders() == 2);
        var live = order.live();
        var now = Instant.ofEpochMilli(env.currentTimeMillis());

        assertThat(Duration.between(now, live.waitingUntil())).isBetween(Duration.ofDays(3), Duration.ofDays(4));
        assertThat(result(order)).isEqualTo(new OrderOutcome("CLOSED", null));
        assertThat(ordering.reminders()).containsExactly(1, 2);
    }

    @Test
    void earlyReceiptSignalIsIgnored() {
        block("payment");
        var order = place();
        await(order, s -> "payment".equals(s.step()));

        order.confirmReceipt();
        gate.countDown();
        await(order, s -> "CONFIRMED".equals(s.status()));
        env.sleep(REMINDER.plusHours(1));
        await(order, s -> s.reminders() == 1);

        assertThat(ordering.reminders()).containsExactly(1);
        assertThat(order.live().status()).isEqualTo("CONFIRMED");
    }

    @Test
    void liveShowsStepAndWaitingUntil() {
        block("delivery");
        var order = place();
        await(order, s -> "delivery".equals(s.step()));
        assertThat(order.live().status()).isEqualTo("PENDING");

        gate.countDown();
        await(order, s -> "CONFIRMED".equals(s.status()));

        var live = order.live();
        var now = Instant.ofEpochMilli(env.currentTimeMillis());
        assertThat(live.step()).isEqualTo("receipt");
        assertThat(Duration.between(now, live.waitingUntil())).isBetween(REMINDER.minusMinutes(1), REMINDER);
    }

    @Test
    void cancelAfterConfirmedIsIgnoredByWorkflow() {
        var order = place();
        await(order, s -> "CONFIRMED".equals(s.status()));

        order.cancel("too late");
        order.confirmReceipt();

        assertThat(result(order).status()).isEqualTo("RECEIVED");
        verify(payment, never()).refund(any());
    }

    /** The update answers where the signal stays silent: REST maps the refusal to 409. */
    @Test
    void cancelUpdateAfterConfirmedIsRefused() {
        var order = place();
        await(order, s -> "CONFIRMED".equals(s.status()));

        assertThatThrownBy(() -> order.cancelOrder("too late"))
                .isInstanceOf(WorkflowUpdateException.class)
                .hasStackTraceContaining("cancel only while PENDING");
        assertThat(order.live().status()).isEqualTo("CONFIRMED");
    }

    @Test
    void receiveUpdateBeforeConfirmedIsRefusedAndAfterwardsAccepted() {
        block("payment");
        var order = place();
        await(order, s -> "payment".equals(s.step()));

        assertThatThrownBy(order::receive).isInstanceOf(WorkflowUpdateException.class);
        gate.countDown();
        await(order, s -> "CONFIRMED".equals(s.status()));
        order.receive();

        assertThat(result(order).status()).isEqualTo("RECEIVED");
    }

    @Test
    void secondCancelUpdateIsRefused() {
        block("payment");
        var order = place();
        await(order, s -> "payment".equals(s.step()));

        order.cancelOrder("customer");

        assertThatThrownBy(() -> order.cancelOrder("again")).isInstanceOf(WorkflowUpdateException.class);
        assertThat(result(order)).isEqualTo(new OrderOutcome("CANCELLED", "cancelled: customer"));
        verify(payment, times(1)).refund(any());
    }

    /**
     * A refusal starts the compensations; a cancel during them used to be accepted (202) and then ignored, the order
     * ending REJECTED against the update's own contract (global review, item 9). The workflow says REJECTING.
     */
    @Test
    void cancelUpdateDuringTheCompensationsOfARefusalIsRefused() throws Exception {
        doThrow(ApplicationFailure.newNonRetryableFailure("out of stock: TONGS-01", InventoryActivities.UNAVAILABLE))
                .when(inventory)
                .reserve(any());
        var refundStarted = new CountDownLatch(1);
        doAnswer(invocation -> {
                    refundStarted.countDown();
                    gate.await(30, TimeUnit.SECONDS);
                    return null;
                })
                .when(payment)
                .refund(any());
        var order = place();
        assertThat(refundStarted.await(10, TimeUnit.SECONDS)).isTrue();

        assertThat(order.live().status()).isEqualTo("REJECTING");
        assertThatThrownBy(() -> order.cancelOrder("too late"))
                .isInstanceOf(WorkflowUpdateException.class)
                .hasStackTraceContaining("cancel only while PENDING");
        gate.countDown();
        assertThat(result(order)).isEqualTo(new OrderOutcome("REJECTED", "out of stock: TONGS-01"));
    }

    private OrderWorkflow place() {
        var order = client.newWorkflowStub(
                OrderWorkflow.class,
                WorkflowOptions.newBuilder()
                        .setWorkflowId(OrderWorkflow.id(orderId))
                        .setTaskQueue(OrderWorkflow.TASK_QUEUE)
                        .build());
        WorkflowClient.start(
                order::run,
                new OrderInput(
                        orderId, "alice", new BigDecimal("120.00"), List.of(new Line("ANVIL-01", 1)), REMINDER, CLOSE));
        return order;
    }

    private OrderOutcome result(OrderWorkflow order) {
        return WorkflowStub.fromTyped(order).getResult(OrderOutcome.class);
    }

    /** Polls the workflow's query (no time skipping) until the condition holds, at most 10 s. */
    private static void await(OrderWorkflow order, Predicate<OrderSnapshot> condition) {
        var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            if (condition.test(order.live())) {
                return;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
        throw new AssertionError("workflow never reached the condition; last: " + order.live());
    }

    /** Makes the step's action wait for {@link #gate} (an activity in flight). */
    private void block(String step) {
        var waiting = (org.mockito.stubbing.Answer<Void>) invocation -> {
            gate.await(30, TimeUnit.SECONDS);
            return null;
        };
        switch (step) {
            case "payment" -> doAnswer(waiting).when(payment).reserve(any());
            case "inventory" -> doAnswer(waiting).when(inventory).reserve(any());
            case "delivery" -> doAnswer(waiting).when(delivery).schedule(any());
            default -> throw new IllegalArgumentException(step);
        }
    }
}
