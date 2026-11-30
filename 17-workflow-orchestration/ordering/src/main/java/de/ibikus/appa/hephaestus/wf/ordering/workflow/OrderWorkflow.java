package de.ibikus.appa.hephaestus.wf.ordering.workflow;

import io.temporal.workflow.QueryMethod;
import io.temporal.workflow.SignalMethod;
import io.temporal.workflow.WorkflowInterface;
import io.temporal.workflow.WorkflowMethod;

/** One order: the saga payment → inventory → delivery with compensations, then the wait for the receipt. */
@WorkflowInterface
public interface OrderWorkflow {

    String TASK_QUEUE = "ordering";

    static String id(java.util.UUID orderId) {
        return "order-" + orderId;
    }

    @WorkflowMethod
    OrderOutcome run(OrderInput input);

    /** The customer got the goods. Ignored unless the order is CONFIRMED. */
    @SignalMethod
    void confirmReceipt();

    /** Cancel while the saga runs: the current step is abandoned and every started step compensated. */
    @SignalMethod
    void cancel(String reason);

    @QueryMethod
    OrderSnapshot live();
}
