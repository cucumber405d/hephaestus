package de.ibikus.appa.hephaestus.contracts.forge.application;

import de.ibikus.appa.hephaestus.contracts.forge.domain.SupplyResult.Delivered;
import de.ibikus.appa.hephaestus.contracts.forge.domain.SupplyResult.PermanentFailure;
import de.ibikus.appa.hephaestus.contracts.forge.domain.SupplyResult.TransientFailure;
import de.ibikus.appa.hephaestus.contracts.forge.domain.WorkOrder;
import de.ibikus.appa.hephaestus.contracts.forge.domain.WorkOrder.Status;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Forge's use cases, behind ports (as in 13). */
@Service
public class WorkOrders {

    private static final Logger log = LoggerFactory.getLogger(WorkOrders.class);

    private final WorkOrderStore store;
    private final MaterialStock stock;
    private final Supplier supplier;
    private final Outcomes outcomes;
    private final Quotes quotes;
    private final TransactionTemplate transactions;

    public WorkOrders(
            WorkOrderStore store,
            MaterialStock stock,
            Supplier supplier,
            Outcomes outcomes,
            Quotes quotes,
            TransactionTemplate transactions) {
        this.store = store;
        this.stock = stock;
        this.supplier = supplier;
        this.outcomes = outcomes;
        this.quotes = quotes;
        this.transactions = transactions;
    }

    /**
     * Once per customer order: a repeated request (Kafka redelivery) changes nothing — the quote is checked only when
     * the work order is created, so a redelivery after expiry does not fail it. {@code quote} is empty for a 1.0.0
     * request: accepted as in 13. A quote that is unknown, expired or does not match fails the work order at once.
     * The request commits first; supplying runs after it, outside the transaction (see supplyOutsideTransaction).
     */
    public void request(UUID orderId, String material, int quantity, Optional<QuoteRef> quote) {
        var created =
                Objects.requireNonNull(transactions.execute(status -> create(orderId, material, quantity, quote)));
        created.ifPresent(this::supplyAfterRequest);
    }

    private Optional<String> create(UUID orderId, String material, int quantity, Optional<QuoteRef> quote) {
        var workOrder = WorkOrder.requested(orderId, material, quantity);
        if (!store.createIfAbsent(workOrder)) {
            return Optional.empty();
        }
        var verdict = quote.map(ref -> quotes.verify(ref, material, quantity)).orElse(Quotes.Verdict.OK);
        if (verdict != Quotes.Verdict.OK) {
            store.failed(workOrder.id(), verdict.reason());
            outcomes.failed(workOrder, verdict.reason());
            return Optional.empty();
        }
        return Optional.of(workOrder.id());
    }

    private void supplyAfterRequest(String id) {
        try {
            supplyOutsideTransaction(id);
        } catch (RuntimeException e) {
            // the request is committed; a failed supply is the retry round's job, not Kafka's redelivery
            log.warn("supply of {} after its request failed; retried on the next round", id, e);
        }
    }

    /**
     * Material from the stock, the shortfall from the supplier. The supplier's HTTP call is not idempotent, so it
     * runs outside any transaction: inside the one that locked the work order and the material row, a slow answer
     * held both locks, and a rollback after the answer (a deadlock, a lost connection) threw away goods the supplier
     * had shipped, so the retry ordered them again. Planning, receipt and allocation each commit on their own.
     * Without a lock across the call, the request and the retry round may both order for the same work order: the
     * surplus stays in the shared stock for the next work orders. An unreachable supplier or a short delivery leaves
     * the work order waiting for the retry.
     */
    void supplyOutsideTransaction(String id) {
        var shortfall = Objects.requireNonNull(transactions.execute(status -> allocate(id)));
        if (shortfall.isEmpty()) {
            return;
        }
        var need = shortfall.get();
        switch (supplier.order(need.material(), need.quantity())) {
            case Delivered delivered -> {
                if (delivered.quantity() > 0) {
                    transactions.executeWithoutResult(status -> stock.add(need.material(), delivered.quantity()));
                }
                transactions.execute(status -> allocate(id));
            }
            case PermanentFailure failure -> {
                var reason = PermanentFailure.NOT_DELIVERABLE.equals(failure.reason())
                        ? "material not deliverable: " + need.material()
                        : "unknown material: " + need.material();
                transactions.executeWithoutResult(status -> failIfWaiting(id, reason));
            }
            case TransientFailure ignored -> {
                // left waiting for the retry round
            }
        }
    }

    /** Takes the material when the stock has enough (the work order is then ready); otherwise the shortfall. */
    private Optional<Shortfall> allocate(String id) {
        var wo = store.lockWaitingForMaterial(id).orElse(null);
        if (wo == null) {
            return Optional.empty();
        }
        var onHand = stock.lockOnHand(wo.material());
        if (onHand < wo.quantity()) {
            return Optional.of(new Shortfall(wo.material(), wo.quantity() - onHand));
        }
        stock.take(wo.material(), wo.quantity());
        store.materialReady(wo.id());
        return Optional.empty();
    }

    private void failIfWaiting(String id, String reason) {
        store.lockWaitingForMaterial(id).ifPresent(wo -> {
            store.failed(wo.id(), reason);
            outcomes.failed(wo, reason);
        });
    }

    /** Each waiting work order on its own: one slow supplier answer or one failure does not hold the others. */
    public void retryWaitingForMaterial() {
        for (var id : store.waitingForMaterial()) {
            try {
                supplyOutsideTransaction(id);
            } catch (RuntimeException e) {
                log.error("supply of {} failed; retried on the next round", id, e);
            }
        }
    }

    private record Shortfall(String material, int quantity) {}

    public List<WorkOrder> list(Status status) {
        return store.list(status);
    }

    @Transactional
    public void start(String id) {
        if (!store.transition(id, Status.PLANNED, Status.IN_PROGRESS, true)) {
            throw refusal(id, "cannot start");
        }
    }

    @Transactional
    public void complete(String id) {
        if (!store.transition(id, Status.IN_PROGRESS, Status.DONE, false)) {
            throw refusal(id, "cannot complete");
        }
        outcomes.completed(store.find(id).orElseThrow());
    }

    private RuntimeException refusal(String id, String what) {
        return store.find(id).isPresent() ? new WorkOrderConflict(id + ": " + what) : new WorkOrderNotFound(id);
    }
}
