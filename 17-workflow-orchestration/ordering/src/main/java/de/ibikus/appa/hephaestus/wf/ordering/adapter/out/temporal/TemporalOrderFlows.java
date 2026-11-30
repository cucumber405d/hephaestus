package de.ibikus.appa.hephaestus.wf.ordering.adapter.out.temporal;

import de.ibikus.appa.hephaestus.wf.ordering.application.OrderFlows;
import de.ibikus.appa.hephaestus.wf.ordering.application.ReceiptProperties;
import de.ibikus.appa.hephaestus.wf.ordering.domain.OrderLine;
import de.ibikus.appa.hephaestus.wf.ordering.workflow.OrderInput;
import de.ibikus.appa.hephaestus.wf.ordering.workflow.OrderWorkflow;
import de.ibikus.appa.hephaestus.wf.ordering.workflow.participants.Line;
import io.temporal.api.enums.v1.WorkflowIdConflictPolicy;
import io.temporal.api.enums.v1.WorkflowIdReusePolicy;
import io.temporal.client.WorkflowClient;
import io.temporal.client.WorkflowExecutionAlreadyStarted;
import io.temporal.client.WorkflowNotFoundException;
import io.temporal.client.WorkflowOptions;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The client side: one workflow per order, id {@code order-<orderId>}. A duplicate id is rejected by the server, so a
 * repeated start (retry, rescuer) never creates a second saga; the receipt durations go into the workflow's input.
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
                WorkflowOptions.newBuilder()
                        .setWorkflowId(OrderWorkflow.id(orderId))
                        .setTaskQueue(OrderWorkflow.TASK_QUEUE)
                        .setWorkflowIdReusePolicy(WorkflowIdReusePolicy.WORKFLOW_ID_REUSE_POLICY_REJECT_DUPLICATE)
                        .setWorkflowIdConflictPolicy(WorkflowIdConflictPolicy.WORKFLOW_ID_CONFLICT_POLICY_FAIL)
                        .build());
        var input = new OrderInput(
                orderId,
                customerId,
                amount,
                lines.stream()
                        .map(line -> new Line(line.sku(), line.quantity()))
                        .toList(),
                receipt.reminderAfter(),
                receipt.autoCloseAfter());
        try {
            WorkflowClient.start(workflow::run, input);
        } catch (WorkflowExecutionAlreadyStarted already) {
            // the order's saga exists (running or finished): nothing to do
        }
    }

    @Override
    public void confirmReceipt(UUID orderId) {
        existing(orderId).confirmReceipt();
    }

    @Override
    public void cancel(UUID orderId, String reason) {
        existing(orderId).cancel(reason);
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

    private OrderWorkflow existing(UUID orderId) {
        return client.newWorkflowStub(OrderWorkflow.class, OrderWorkflow.id(orderId));
    }
}
