package de.ibikus.appa.hephaestus.wf.ordering.adapter.out.temporal;

import de.ibikus.appa.hephaestus.wf.ordering.application.FlowsUnavailableException;
import de.ibikus.appa.hephaestus.wf.ordering.application.Order;
import de.ibikus.appa.hephaestus.wf.ordering.application.OrderFlows;
import de.ibikus.appa.hephaestus.wf.ordering.application.OrderStateConflict;
import de.ibikus.appa.hephaestus.wf.ordering.application.ReceiptProperties;
import de.ibikus.appa.hephaestus.wf.ordering.domain.OrderLine;
import de.ibikus.appa.hephaestus.wf.ordering.workflow.OrderInput;
import de.ibikus.appa.hephaestus.wf.ordering.workflow.OrderWorkflow;
import de.ibikus.appa.hephaestus.wf.ordering.workflow.participants.Line;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.temporal.api.enums.v1.WorkflowIdConflictPolicy;
import io.temporal.api.enums.v1.WorkflowIdReusePolicy;
import io.temporal.client.WorkflowClient;
import io.temporal.client.WorkflowException;
import io.temporal.client.WorkflowExecutionAlreadyStarted;
import io.temporal.client.WorkflowNotFoundException;
import io.temporal.client.WorkflowOptions;
import io.temporal.client.WorkflowUpdateException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The client side: one workflow per order, id {@code order-<orderId>}. A duplicate id is rejected by the server, so a
 * repeated start (retry, rescuer) never creates a second saga; the receipt durations go into the workflow's input.
 * Receipt and cancel are updates: the workflow answers, and its refusal becomes a 409 here.
 */
@Component
class TemporalOrderFlows implements OrderFlows {

    private final WorkflowClient client;
    private final ReceiptProperties receipt;

    TemporalOrderFlows(WorkflowClient client, ReceiptProperties receipt) {
        this.client = client;
        this.receipt = receipt;
    }

    @Override
    public void start(UUID orderId, String customerId, BigDecimal amount, List<OrderLine> lines) {
        var workflow = client.newWorkflowStub(
                OrderWorkflow.class,
                options(orderId)
                        .setWorkflowIdConflictPolicy(WorkflowIdConflictPolicy.WORKFLOW_ID_CONFLICT_POLICY_FAIL)
                        .build());
        try {
            WorkflowClient.start(workflow::run, input(orderId, customerId, amount, lines));
        } catch (WorkflowExecutionAlreadyStarted already) {
            // the order's saga exists (running or finished): nothing to do
        }
    }

    @Override
    public void confirmReceipt(UUID orderId) {
        try {
            existing(orderId).receive();
        } catch (WorkflowNotFoundException closed) {
            throw new OrderStateConflict("order " + orderId + ": its workflow is closed");
        } catch (WorkflowUpdateException refused) {
            throw new OrderStateConflict("order " + orderId + ": " + reason(refused));
        } catch (WorkflowException | StatusRuntimeException e) {
            throw unavailableOrConflict(orderId, e);
        }
    }

    @Override
    public void cancel(Order order, String reason) {
        try {
            existing(order.id()).cancelOrder(reason);
        } catch (WorkflowNotFoundException none) {
            startCancelled(order, reason);
        } catch (WorkflowUpdateException refused) {
            throw new OrderStateConflict("order " + order.id() + ": " + reason(refused));
        } catch (WorkflowException | StatusRuntimeException e) {
            if (!notFound(e)) {
                throw unavailableOrConflict(order.id(), e);
            }
            startCancelled(order, reason);
        }
    }

    @Override
    public Optional<Live> live(UUID orderId) {
        try {
            var snapshot = existing(orderId).live();
            return Optional.of(
                    new Live(snapshot.status(), snapshot.step(), snapshot.waitingUntil(), snapshot.reminders()));
        } catch (WorkflowNotFoundException missing) {
            return Optional.empty();
        }
    }

    /**
     * No workflow yet (its start failed, the rescuer has not come by): signal-with-start, so the workflow begins
     * with the cancel and ends CANCELLED before its first step. A finished workflow with this id rejects it.
     */
    private void startCancelled(Order order, String reason) {
        var workflow =
                client.newWorkflowStub(OrderWorkflow.class, options(order.id()).build());
        var request = client.newSignalWithStartRequest();
        request.add(workflow::run, input(order.id(), order.customerId(), order.amount(), order.lines()));
        request.add(workflow::cancel, reason);
        try {
            client.signalWithStart(request);
        } catch (WorkflowExecutionAlreadyStarted closed) {
            throw new OrderStateConflict("order " + order.id() + ": its workflow is closed");
        } catch (WorkflowException | StatusRuntimeException e) {
            throw unavailableOrConflict(order.id(), e);
        }
    }

    private RuntimeException unavailableOrConflict(UUID orderId, Exception e) {
        if (notFound(e)) {
            return new OrderStateConflict("order " + orderId + ": its workflow is closed");
        }
        return new FlowsUnavailableException("Temporal did not answer for order " + orderId, e);
    }

    private static boolean notFound(Throwable e) {
        for (var cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof StatusRuntimeException grpc && grpc.getStatus().getCode() == Status.Code.NOT_FOUND) {
                return true;
            }
        }
        return false;
    }

    private static String reason(WorkflowUpdateException refused) {
        for (Throwable cause = refused; cause != null; cause = cause.getCause()) {
            if (cause instanceof io.temporal.failure.ApplicationFailure failure) {
                return failure.getOriginalMessage();
            }
        }
        return refused.getMessage();
    }

    private WorkflowOptions.Builder options(UUID orderId) {
        return WorkflowOptions.newBuilder()
                .setWorkflowId(OrderWorkflow.id(orderId))
                .setTaskQueue(OrderWorkflow.TASK_QUEUE)
                .setWorkflowIdReusePolicy(WorkflowIdReusePolicy.WORKFLOW_ID_REUSE_POLICY_REJECT_DUPLICATE);
    }

    private OrderInput input(UUID orderId, String customerId, BigDecimal amount, List<OrderLine> lines) {
        return new OrderInput(
                orderId,
                customerId,
                amount,
                lines.stream()
                        .map(line -> new Line(line.sku(), line.quantity()))
                        .toList(),
                receipt.reminderAfter(),
                receipt.autoCloseAfter());
    }

    private OrderWorkflow existing(UUID orderId) {
        return client.newWorkflowStub(OrderWorkflow.class, OrderWorkflow.id(orderId));
    }
}
