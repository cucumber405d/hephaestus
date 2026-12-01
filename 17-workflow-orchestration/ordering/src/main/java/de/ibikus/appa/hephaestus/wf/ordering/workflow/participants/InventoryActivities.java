package de.ibikus.appa.hephaestus.wf.ordering.workflow.participants;

import io.temporal.activity.ActivityInterface;

/**
 * Copy of the participant's contract (no shared libraries between services): names, prefix and types must match.
 * The stock step as Temporal activities on task queue "inventory" (types InventoryReserve, InventoryRelease); Ordering's
 * workflow keeps a copy. A missing quantity is a non-retryable failure of type {@code StockUnavailable}.
 */
@ActivityInterface(namePrefix = "Inventory")
public interface InventoryActivities {

    String UNAVAILABLE = "StockUnavailable";

    void reserve(StockRequest request);

    void release(StockRequest request);
}
