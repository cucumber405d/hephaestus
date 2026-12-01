package de.ibikus.appa.hephaestus.wf.ordering.workflow;

import io.temporal.workflow.QueryMethod;
import io.temporal.workflow.SignalMethod;
import io.temporal.workflow.UpdateMethod;
import io.temporal.workflow.UpdateValidatorMethod;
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

    /**
     * The customer got the goods. Ignored unless the order is CONFIRMED. A signal has no answer: Ordering's REST
     * uses {@link #receive()}; the signal stays because recorded v1 histories contain it (replay needs a handler).
     */
    @SignalMethod
    void confirmReceipt();

    /**
     * Cancel while the saga runs: the current step is abandoned and every started step compensated. Also the
     * signal of signal-with-start, for an order whose workflow was never started.
     */
    @SignalMethod
    void cancel(String reason);

    /** {@link #confirmReceipt()} with an answer: refused by {@link #validateReceive()} unless CONFIRMED. */
    @UpdateMethod
    void receive();

    @UpdateValidatorMethod(updateName = "receive")
    void validateReceive();

    /**
     * {@link #cancel(String)} with an answer: the workflow itself decides, so a database that still says PENDING
     * cannot get a cancel accepted and then ignored.
     */
    @UpdateMethod
    void cancelOrder(String reason);

    @UpdateValidatorMethod(updateName = "cancelOrder")
    void validateCancelOrder(String reason);

    @QueryMethod
    OrderSnapshot live();
}
