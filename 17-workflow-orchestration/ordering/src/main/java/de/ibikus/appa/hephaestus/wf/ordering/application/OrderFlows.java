package de.ibikus.appa.hephaestus.wf.ordering.application;

import de.ibikus.appa.hephaestus.wf.ordering.domain.OrderLine;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The order workflows in Temporal: start one per order, signal it, query it. */
public interface OrderFlows {

    /** Starts the workflow of the order; one already running (or finished) with this id is not an error. */
    void start(UUID orderId, String customerId, BigDecimal amount, List<OrderLine> lines);

    /** Asks the workflow; {@link OrderStateConflict} if it refuses, {@link FlowsUnavailableException} if unreachable. */
    void confirmReceipt(UUID orderId);

    /**
     * Asks the workflow to cancel; an order without a workflow gets one that starts cancelled. {@link
     * OrderStateConflict} if the workflow refuses (or is closed), {@link FlowsUnavailableException} if unreachable.
     */
    void cancel(Order order, String reason);

    /** The workflow's own view, also for a finished workflow; empty if there is none. */
    Optional<Live> live(UUID orderId);

    record Live(String status, String step, Instant waitingUntil, int reminders) {}
}
