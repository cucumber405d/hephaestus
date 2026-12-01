package de.ibikus.appa.hephaestus.wf.inventory.adapter.in.temporal;

import de.ibikus.appa.hephaestus.wf.inventory.adapter.in.admin.Levers;
import de.ibikus.appa.hephaestus.wf.inventory.api.InventoryActivities;
import de.ibikus.appa.hephaestus.wf.inventory.api.StockRequest;
import de.ibikus.appa.hephaestus.wf.inventory.application.StockService;
import de.ibikus.appa.hephaestus.wf.inventory.domain.Outcome;
import de.ibikus.appa.hephaestus.wf.inventory.domain.Want;
import io.temporal.failure.ApplicationFailure;
import org.springframework.stereotype.Component;

/**
 * The worker side of the stock step. Missing stock is a non-retryable {@link ApplicationFailure}; any other exception
 * is retried by Temporal. A reservation blocked by an earlier release (already compensated) returns quietly.
 */
@Component("inventoryActivities")
class InventoryActivitiesImpl implements InventoryActivities {

    private final StockService stock;
    private final Levers levers;

    InventoryActivitiesImpl(StockService stock, Levers levers) {
        this.stock = stock;
        this.levers = levers;
    }

    @Override
    public void reserve(StockRequest request) {
        levers.enter();
        var wants = request.lines().stream()
                .map(line -> new Want(line.sku(), line.quantity()))
                .toList();
        var reservation = stock.reserve(request.orderId(), wants);
        if (reservation.outcome() == Outcome.UNAVAILABLE) {
            var reason =
                    reservation.missingSku() == null ? "out of stock" : "out of stock: " + reservation.missingSku();
            throw ApplicationFailure.newNonRetryableFailure(reason, UNAVAILABLE);
        }
    }

    @Override
    public void release(StockRequest request) {
        levers.enter();
        stock.release(request.orderId());
    }
}
