package de.ibikus.appa.hephaestus.wf.ordering.workflow;

import de.ibikus.appa.hephaestus.wf.ordering.workflow.participants.DeliveryActivities;
import de.ibikus.appa.hephaestus.wf.ordering.workflow.participants.DeliveryRequest;
import de.ibikus.appa.hephaestus.wf.ordering.workflow.participants.InventoryActivities;
import de.ibikus.appa.hephaestus.wf.ordering.workflow.participants.PaymentActivities;
import de.ibikus.appa.hephaestus.wf.ordering.workflow.participants.PaymentRequest;
import de.ibikus.appa.hephaestus.wf.ordering.workflow.participants.StockRequest;
import io.temporal.activity.ActivityCancellationType;
import io.temporal.activity.ActivityOptions;
import io.temporal.api.enums.v1.RetryState;
import io.temporal.common.RetryOptions;
import io.temporal.failure.ActivityFailure;
import io.temporal.failure.ApplicationFailure;
import io.temporal.failure.CanceledFailure;
import io.temporal.failure.TimeoutFailure;
import io.temporal.workflow.CancellationScope;
import io.temporal.workflow.Workflow;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * The saga of 10 as durable code. Each step runs as an activity on the participant's task queue; its compensation is
 * pushed before the step starts, so a step that was abandoned (timeout, cancel) is compensated too — safe, because the
 * participants remember a compensation that came first. A business refusal is certain to have changed nothing: its
 * compensation is dropped. Compensations run in reverse order in a detached scope (a cancel cannot stop them) and are
 * retried until they succeed. After CONFIRMED the workflow waits for the receipt on durable timers.
 *
 * <p>Workflow code must be deterministic: no clock, randomness, I/O or configuration here — time comes from
 * {@link Workflow#currentTimeMillis()}, everything else from the input and from activities.
 */
public class OrderWorkflowImpl implements OrderWorkflow {

    static final String PAYMENT_QUEUE = "payment";
    static final String INVENTORY_QUEUE = "inventory";
    static final String DELIVERY_QUEUE = "delivery";
    static final Duration STEP_TIMEOUT = Duration.ofSeconds(10);
    static final Duration DELIVERY_DEADLINE = Duration.ofSeconds(30);
    static final String SECOND_REMINDER = "second-reminder";

    private static final RetryOptions RETRY = RetryOptions.newBuilder()
            .setInitialInterval(Duration.ofSeconds(1))
            .setBackoffCoefficient(2)
            .setMaximumInterval(Duration.ofSeconds(30))
            .build();
    private static final RetryOptions STEP_RETRY = RetryOptions.newBuilder(RETRY)
            .setDoNotRetry(PaymentActivities.DECLINED, InventoryActivities.UNAVAILABLE, DeliveryActivities.FAILED)
            .build();

    private final PaymentActivities payment =
            Workflow.newActivityStub(PaymentActivities.class, stepOptions(PAYMENT_QUEUE));
    private final InventoryActivities inventory =
            Workflow.newActivityStub(InventoryActivities.class, stepOptions(INVENTORY_QUEUE));
    private final DeliveryActivities delivery = Workflow.newActivityStub(
            DeliveryActivities.class,
            ActivityOptions.newBuilder(stepOptions(DELIVERY_QUEUE))
                    .setScheduleToCloseTimeout(DELIVERY_DEADLINE)
                    .build());
    private final PaymentActivities refunds =
            Workflow.newActivityStub(PaymentActivities.class, compensationOptions(PAYMENT_QUEUE));
    private final InventoryActivities releases =
            Workflow.newActivityStub(InventoryActivities.class, compensationOptions(INVENTORY_QUEUE));
    private final DeliveryActivities cancels =
            Workflow.newActivityStub(DeliveryActivities.class, compensationOptions(DELIVERY_QUEUE));
    private final OrderingActivities ordering = Workflow.newActivityStub(
            OrderingActivities.class,
            ActivityOptions.newBuilder()
                    .setTaskQueue(TASK_QUEUE)
                    .setStartToCloseTimeout(STEP_TIMEOUT)
                    .setRetryOptions(RETRY)
                    .build());

    private final Deque<Runnable> compensations = new ArrayDeque<>();
    private OrderInput input;
    private String status = "PENDING";
    private String step = "start";
    private Instant waitingUntil;
    private int reminders;
    private boolean receiptConfirmed;
    private boolean cancelRequested;
    private boolean rejecting;
    private String cancelReason;
    private CancellationScope saga;

    @Override
    public OrderOutcome run(OrderInput input) {
        this.input = input;
        saga = Workflow.newCancellationScope(this::steps);
        try {
            if (cancelRequested) {
                throw new CanceledFailure("cancelled before the first step");
            }
            saga.run();
        } catch (ActivityFailure failure) {
            if (cancelRequested) {
                return cancelled();
            }
            return rejected(failure);
        } catch (CanceledFailure canceled) {
            return cancelled();
        }
        if (cancelRequested) {
            return cancelled();
        }
        return awaitReceipt();
    }

    @Override
    public void confirmReceipt() {
        if ("CONFIRMED".equals(status)) {
            receiptConfirmed = true;
        }
    }

    @Override
    public void cancel(String reason) {
        if (!"PENDING".equals(currentStatus()) || cancelRequested) {
            return;
        }
        cancelRequested = true;
        cancelReason = reason;
        if (saga != null) {
            saga.cancel();
        }
    }

    @Override
    public void receive() {
        confirmReceipt();
    }

    @Override
    public void validateReceive() {
        if (!"CONFIRMED".equals(status)) {
            throw new IllegalStateException("order is " + status + ", receipt only for CONFIRMED");
        }
    }

    @Override
    public void cancelOrder(String reason) {
        cancel(reason);
    }

    @Override
    public void validateCancelOrder(String reason) {
        if (!"PENDING".equals(currentStatus())) {
            throw new IllegalStateException("order is " + currentStatus() + ", cancel only while PENDING");
        }
        if (cancelRequested) {
            throw new IllegalStateException("cancel already requested");
        }
    }

    @Override
    public OrderSnapshot live() {
        return new OrderSnapshot(currentStatus(), step, waitingUntil, reminders);
    }

    private void steps() {
        var id = input.orderId();
        var money = new PaymentRequest(id, input.customerId(), input.amount());
        var goods = new StockRequest(id, input.lines());
        var parcel = new DeliveryRequest(id, input.customerId());
        step("payment", () -> payment.reserve(money), () -> {
            refunds.refund(money);
            ordering.record(id, status, "payment refunded");
        });
        ordering.record(id, status, "payment reserved");
        step("inventory", () -> inventory.reserve(goods), () -> {
            releases.release(goods);
            ordering.record(id, status, "stock released");
        });
        ordering.record(id, status, "stock reserved");
        step("delivery", () -> delivery.schedule(parcel), () -> {
            cancels.cancel(parcel);
            ordering.record(id, status, "delivery cancelled");
        });
        ordering.record(id, status, "delivery scheduled");
    }

    private void step(String name, Runnable action, Runnable compensation) {
        if (cancelRequested) {
            throw new CanceledFailure("cancelled before " + name);
        }
        step = name;
        compensations.push(compensation);
        try {
            action.run();
        } catch (ActivityFailure failure) {
            if (failure.getCause() instanceof ApplicationFailure refusal && refusal.isNonRetryable()) {
                compensations.pop();
            }
            throw failure;
        }
    }

    /**
     * REJECTING while a refusal's compensations run: the order is decided, so a cancel now is refused instead of
     * accepted and ignored (global review, item 9). A query-only state: the database and {@code Status} keep PENDING
     * until REJECTED, and no workflow command changes, so running workflows replay as before.
     */
    private String currentStatus() {
        return rejecting && "PENDING".equals(status) ? "REJECTING" : status;
    }

    private OrderOutcome rejected(ActivityFailure failure) {
        rejecting = true;
        // The deadline passed: either during an attempt (TimeoutFailure) or because the next retry would miss
        // scheduleToClose — then Temporal reports the last attempt's error with retry state TIMEOUT
        var timeout = failure.getCause() instanceof TimeoutFailure
                || failure.getRetryState() == RetryState.RETRY_STATE_TIMEOUT;
        var reason = timeout
                ? "timeout at step " + step
                : failure.getCause() instanceof ApplicationFailure refusal
                        ? refusal.getOriginalMessage()
                        : failure.getMessage();
        ordering.record(input.orderId(), status, timeout ? reason : label(step) + ": " + reason);
        compensate();
        return finish("REJECTED", reason);
    }

    private OrderOutcome cancelled() {
        compensate();
        return finish("CANCELLED", "cancelled: " + cancelReason);
    }

    private void compensate() {
        Workflow.newDetachedCancellationScope(() -> {
                    while (!compensations.isEmpty()) {
                        compensations.pop().run();
                    }
                })
                .run();
    }

    private OrderOutcome awaitReceipt() {
        var id = input.orderId();
        status = "CONFIRMED";
        step = "receipt";
        ordering.record(id, status, "order confirmed");
        var confirmedAt = now();
        waitingUntil = confirmedAt.plus(input.reminderAfter());
        var received = Workflow.await(input.reminderAfter(), () -> receiptConfirmed);
        if (!received) {
            reminders++;
            ordering.remind(id, reminders);
            var waitedFor = input.reminderAfter();
            if (secondReminder()) {
                var midpoint =
                        input.reminderAfter().plus(input.autoCloseAfter()).dividedBy(2);
                waitingUntil = confirmedAt.plus(midpoint);
                received = Workflow.await(midpoint.minus(waitedFor), () -> receiptConfirmed);
                waitedFor = midpoint;
                if (!received) {
                    reminders++;
                    ordering.remind(id, reminders);
                }
            }
            if (!received) {
                waitingUntil = confirmedAt.plus(input.autoCloseAfter());
                received = Workflow.await(input.autoCloseAfter().minus(waitedFor), () -> receiptConfirmed);
            }
        }
        waitingUntil = null;
        return received ? finish("RECEIVED", null) : finish("CLOSED", null);
    }

    /**
     * v2 adds a reminder at the midpoint. A workflow that already passed this point under v1 has no version marker
     * in its history, so {@code getVersion} returns DEFAULT_VERSION on replay and it stays on the v1 path.
     */
    private static boolean secondReminder() {
        return switch (WorkflowVariant.current()) {
            case V1 -> false;
            case UNSAFE -> true;
            case V2 -> Workflow.getVersion(SECOND_REMINDER, Workflow.DEFAULT_VERSION, 1) == 1;
        };
    }

    private OrderOutcome finish(String finalStatus, String reason) {
        status = finalStatus;
        step = "done";
        var entry = switch (finalStatus) {
            case "RECEIVED" -> "receipt confirmed";
            case "CLOSED" -> "closed without receipt";
            default -> reason;
        };
        Workflow.newDetachedCancellationScope(() -> ordering.record(input.orderId(), finalStatus, entry))
                .run();
        return new OrderOutcome(finalStatus, reason);
    }

    private static String label(String step) {
        return switch (step) {
            case "payment" -> "payment declined";
            case "inventory" -> "stock unavailable";
            case "delivery" -> "delivery failed";
            default -> step + " failed";
        };
    }

    private static Instant now() {
        return Instant.ofEpochMilli(Workflow.currentTimeMillis());
    }

    private static ActivityOptions stepOptions(String queue) {
        return ActivityOptions.newBuilder()
                .setTaskQueue(queue)
                .setStartToCloseTimeout(STEP_TIMEOUT)
                .setRetryOptions(STEP_RETRY)
                .setCancellationType(ActivityCancellationType.ABANDON)
                .build();
    }

    private static ActivityOptions compensationOptions(String queue) {
        return ActivityOptions.newBuilder()
                .setTaskQueue(queue)
                .setStartToCloseTimeout(STEP_TIMEOUT)
                .setRetryOptions(RETRY)
                .build();
    }
}
