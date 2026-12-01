package de.ibikus.appa.hephaestus.wf.ordering.application;

import de.ibikus.appa.hephaestus.wf.ordering.domain.Catalog;
import de.ibikus.appa.hephaestus.wf.ordering.domain.OrderLine;
import de.ibikus.appa.hephaestus.wf.ordering.domain.Status;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Ordering's use cases. Placing writes the order first (its own transaction), then starts the workflow; a failed start
 * leaves the order PENDING for the rescuer. Everything the saga does afterwards is recorded by the workflow.
 */
@Service
public class OrderService {

    private static final Logger LOG = LoggerFactory.getLogger(OrderService.class);

    private final Orders orders;
    private final OrderFlows flows;
    private final TransactionTemplate tx;
    private final Clock clock;

    public OrderService(Orders orders, OrderFlows flows, TransactionTemplate tx, Clock clock) {
        this.orders = orders;
        this.flows = flows;
        this.tx = tx;
        this.clock = clock;
    }

    public Order place(String customerId, List<OrderLine> lines, String idempotencyKey) {
        var amount = Catalog.total(lines);
        var now = clock.instant();
        var candidate = new Order(UUID.randomUUID(), customerId, Status.PENDING, amount, null, lines, now);
        var order = tx.execute(status -> orders.insertOrGet(candidate, idempotencyKey));
        if (order.id().equals(candidate.id())) {
            orders.note(order.id(), "order placed", now);
            start(order);
        }
        return order;
    }

    /** Starts the workflow of an order; failures are logged, the order stays PENDING for the rescuer. */
    public void start(Order order) {
        try {
            flows.start(order.id(), order.customerId(), order.amount(), order.lines());
        } catch (RuntimeException e) {
            LOG.warn("Workflow of order {} not started yet: {}", order.id(), e.getMessage());
        }
    }

    /** Starts the workflows of PENDING orders older than {@code staleAfter}; a running one is left as it is. */
    public int rescue(Duration staleAfter) {
        var stale = orders.pendingCreatedBefore(clock.instant().minus(staleAfter));
        stale.forEach(this::start);
        return stale.size();
    }

    public Order find(UUID id) {
        return orders.find(id).orElseThrow(() -> new OrderNotFoundException(id));
    }

    public List<HistoryEntry> history(UUID id) {
        find(id);
        return orders.historyOf(id);
    }

    /** The customer got the goods: only a CONFIRMED order waits for this. */
    public void confirmReceipt(UUID id) {
        var order = find(id);
        if (order.status() != Status.CONFIRMED) {
            throw new OrderStateConflict("order " + id + " is " + order.status() + ", receipt only for CONFIRMED");
        }
        flows.confirmReceipt(id);
    }

    /**
     * Cancel while the saga runs. The workflow decides (it may already be past PENDING even if this database is not);
     * only a cancel it accepted is marked here.
     */
    public void cancel(UUID id, String reason) {
        var order = find(id);
        if (order.status() != Status.PENDING) {
            throw new OrderStateConflict("order " + id + " is " + order.status() + ", cancel only while PENDING");
        }
        flows.cancel(order, reason == null || reason.isBlank() ? "customer" : reason);
        var marked = tx.execute(status -> orders.markCancelRequested(id, clock.instant()));
        if (!Boolean.TRUE.equals(marked)) {
            throw new OrderStateConflict("order " + id + ": cancel already requested");
        }
    }

    public OrderFlows.Live live(UUID id) {
        find(id);
        return flows.live(id).orElseThrow(() -> new OrderNotFoundException(id));
    }

    /** Counts orders waiting for the receipt longer than {@code olderThan}, stores and returns the count. */
    public int digest(Duration olderThan) {
        var now = clock.instant();
        var waiting = orders.confirmedBefore(now.minus(olderThan));
        orders.digest(now, waiting);
        LOG.info("Digest: {} orders wait for the receipt longer than {}", waiting, olderThan);
        return waiting;
    }

    public List<Orders.Digest> digests() {
        return orders.digests();
    }

    /** Called by the workflow's activity: status and history of the order. */
    public void record(UUID id, Status status, String entry) {
        orders.record(id, status, entry, clock.instant());
    }

    public void note(UUID id, String entry) {
        orders.note(id, entry, clock.instant());
    }
}
