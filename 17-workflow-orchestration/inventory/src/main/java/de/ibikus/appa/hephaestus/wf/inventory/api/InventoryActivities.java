package de.ibikus.appa.hephaestus.wf.inventory.api;

import io.temporal.activity.ActivityInterface;

/**
 * The stock step as Temporal activities on task queue "inventory" (types InventoryReserve, InventoryRelease); Ordering's
 * workflow keeps a copy. A missing quantity is a non-retryable failure of type {@code StockUnavailable}.
 */
@ActivityInterface(namePrefix = "Inventory")
public interface InventoryActivities {

    String UNAVAILABLE = "StockUnavailable";

    void reserve(StockRequest request);

    void release(StockRequest request);
}
