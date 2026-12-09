package de.ibikus.appa.hephaestus.es.forge.application;

import de.ibikus.appa.hephaestus.es.forge.application.eventstore.ConcurrencyConflict;
import de.ibikus.appa.hephaestus.es.forge.domain.SupplyResult.Delivered;
import de.ibikus.appa.hephaestus.es.forge.domain.SupplyResult.PermanentFailure;
import de.ibikus.appa.hephaestus.es.forge.domain.SupplyResult.TransientFailure;
import de.ibikus.appa.hephaestus.es.forge.domain.material.MaterialCommand.Receive;
import de.ibikus.appa.hephaestus.es.forge.domain.material.MaterialCommand.Take;
import de.ibikus.appa.hephaestus.es.forge.domain.material.MaterialDecider;
import de.ibikus.appa.hephaestus.es.forge.domain.material.MaterialEvent.StockReceived.Source;
import de.ibikus.appa.hephaestus.es.forge.domain.workorder.WorkOrderCommand;
import de.ibikus.appa.hephaestus.es.forge.domain.workorder.WorkOrderCommand.Allocate;
import de.ibikus.appa.hephaestus.es.forge.domain.workorder.WorkOrderCommand.Complete;
import de.ibikus.appa.hephaestus.es.forge.domain.workorder.WorkOrderCommand.Fail;
import de.ibikus.appa.hephaestus.es.forge.domain.workorder.WorkOrderCommand.Request;
import de.ibikus.appa.hephaestus.es.forge.domain.workorder.WorkOrderCommand.Start;
import de.ibikus.appa.hephaestus.es.forge.domain.workorder.WorkOrderDecider;
import de.ibikus.appa.hephaestus.es.forge.domain.workorder.WorkOrderState.Status;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Forge's use cases on the journal: load the stream, decide, append. Everything a command changes is appended in its
 * transaction; the ForgeEvent for Ordering is derived from the journal afterwards (the publisher), and the smith's
 * list is a projection.
 */
@Service
public class WorkOrders {

    private static final Logger log = LoggerFactory.getLogger(WorkOrders.class);
    private static final int RECEIPT_ATTEMPTS = 3;

    private final WorkOrderRepository workOrders;
    private final MaterialRepository materials;
    private final WorkshopBoard board;
    private final Supplier supplier;
    private final Quotes quotes;
    private final TransactionTemplate transactions;

    public WorkOrders(
            WorkOrderRepository workOrders,
            MaterialRepository materials,
            WorkshopBoard board,
            Supplier supplier,
            Quotes quotes,
            TransactionTemplate transactions) {
        this.workOrders = workOrders;
        this.materials = materials;
        this.board = board;
        this.supplier = supplier;
        this.quotes = quotes;
        this.transactions = transactions;
    }

    /**
     * Once per customer order: the stream id follows from the order, so a repeated request (Kafka redelivery) finds
     * the stream and appends nothing. {@code quote} is empty for a 1.0.0 request (accepted as in 13); a quote that is
     * unknown, expired or does not match fails the work order at once — checked only when the stream is created.
     * The request commits first; supplying runs after it, outside the transaction (see supplyOutsideTransaction).
     */
    public void request(UUID orderId, String material, int quantity, Optional<QuoteRef> quote) {
        var id = WorkOrderDecider.idFor(orderId);
        Boolean accepted = transactions.execute(status -> {
            var loaded = workOrders.load(id);
            var events =
                    new ArrayList<>(WorkOrderDecider.decide(new Request(orderId, material, quantity), loaded.state()));
            if (events.isEmpty()) {
                return false;
            }
            var verdict =
                    quote.map(ref -> quotes.verify(ref, material, quantity)).orElse(Quotes.Verdict.OK);
            if (verdict != Quotes.Verdict.OK) {
                var requested = WorkOrderDecider.fold(events);
                events.addAll(WorkOrderDecider.decide(new Fail(verdict.reason()), requested));
            }
            workOrders.save(id, loaded, events, metadata(orderId));
            return verdict == Quotes.Verdict.OK;
        });
        if (Boolean.TRUE.equals(accepted)) {
            try {
                supplyOutsideTransaction(id);
            } catch (RuntimeException e) {
                // the request is committed; a failed supply is the retry round's job, not Kafka's redelivery
                log.warn("supply of {} after its request failed; retried on the next round", id, e);
            }
        }
    }

    /**
     * Material from the stock, the shortfall from the supplier. The supplier's HTTP call is not idempotent, so it
     * runs outside any transaction: inside, a rollback (a concurrent writer, a lost connection) threw away the
     * StockReceived of goods that had come and the retry ordered them again, and the open transaction held its xid
     * and delayed every projection. The receipt commits on its own (retried on a conflict: receiving adds, so the
     * order of concurrent receipts does not matter), then the allocation in a second transaction. An unreachable
     * supplier, a short delivery (what came is stock) or none at all leave the work order waiting for the retry.
     */
    void supplyOutsideTransaction(String id) {
        var wo = workOrders.load(id);
        if (wo.state().status() != Status.WAITING_FOR_MATERIAL) {
            return;
        }
        var state = wo.state();
        var meta = metadata(state.orderId());
        var shortfall =
                state.quantity() - materials.load(state.material()).state().onHand();
        if (shortfall > 0) {
            switch (supplier.order(state.material(), shortfall)) {
                case Delivered delivered -> {
                    if (delivered.quantity() <= 0) {
                        log.warn("supplier delivered nothing for {}; {} waits for the retry", state.material(), id);
                        return;
                    }
                    receive(state.material(), delivered.quantity(), meta);
                }
                case PermanentFailure failure -> {
                    var reason = PermanentFailure.NOT_DELIVERABLE.equals(failure.reason())
                            ? "material not deliverable: " + state.material()
                            : "unknown material: " + state.material();
                    transactions.executeWithoutResult(status -> failIfWaiting(id, reason, meta));
                    return;
                }
                case TransientFailure ignored -> {
                    return;
                }
            }
        }
        transactions.executeWithoutResult(status -> allocate(id, meta));
    }

    /** The delivered goods into the material's stream, each attempt in its own transaction. */
    private void receive(String code, int quantity, Map<String, String> meta) {
        for (int attempt = 1; ; attempt++) {
            try {
                transactions.executeWithoutResult(status -> {
                    var material = materials.load(code);
                    materials.save(
                            material,
                            MaterialDecider.decide(new Receive(quantity, Source.SUPPLIER), material.state()),
                            meta);
                });
                return;
            } catch (ConcurrencyConflict e) {
                if (attempt == RECEIPT_ATTEMPTS) {
                    log.error("{} pieces of {} delivered but not recorded after {} attempts", quantity, code, attempt);
                    throw e;
                }
            }
        }
    }

    /** Take the material and allocate it, if the work order still waits and the stock suffices. */
    private void allocate(String id, Map<String, String> meta) {
        var wo = workOrders.load(id);
        if (wo.state().status() != Status.WAITING_FOR_MATERIAL) {
            return;
        }
        var state = wo.state();
        var material = materials.load(state.material());
        if (material.state().onHand() < state.quantity()) {
            log.warn(
                    "short delivery of {}: {} on hand, {} needed; {} waits for the retry",
                    state.material(),
                    material.state().onHand(),
                    state.quantity(),
                    id);
            return;
        }
        materials.save(material, MaterialDecider.decide(new Take(state.quantity(), id), material.state()), meta);
        workOrders.save(id, wo, WorkOrderDecider.decide(new Allocate(), state), meta);
    }

    private void failIfWaiting(String id, String reason, Map<String, String> meta) {
        var wo = workOrders.load(id);
        if (wo.state().status() == Status.WAITING_FOR_MATERIAL) {
            workOrders.save(id, wo, WorkOrderDecider.decide(new Fail(reason), wo.state()), meta);
        }
    }

    /** Each waiting work order on its own (from the board): one slow supplier answer does not hold the others. */
    public void retryWaitingForMaterial() {
        for (var id : board.waitingForMaterial()) {
            try {
                supplyOutsideTransaction(id);
            } catch (ConcurrencyConflict e) {
                log.info("supply of {} raced another writer; retried on the next round", id);
            } catch (RuntimeException e) {
                // one work order that cannot be supplied must not keep the others waiting
                log.error("supply of {} failed; retried on the next round", id, e);
            }
        }
    }

    @Transactional
    public void start(String id, String smith) {
        decideAndSave(id, new Start(smith));
    }

    @Transactional
    public void complete(String id) {
        decideAndSave(id, new Complete());
    }

    /** The material's stock as the journal said at {@code at}. */
    public int stockAt(String material, Instant at) {
        return materials.onHandAt(material, at);
    }

    private void decideAndSave(String id, WorkOrderCommand command) {
        var loaded = workOrders.load(id);
        if (loaded.state().status() == Status.NEW) {
            throw new WorkOrderNotFound(id);
        }
        var events = WorkOrderDecider.decide(command, loaded.state());
        workOrders.save(id, loaded, events, metadata(loaded.state().orderId()));
    }

    private static Map<String, String> metadata(UUID orderId) {
        return Map.of("correlationId", String.valueOf(orderId));
    }
}
