package de.ibikus.appa.hephaestus.wf.delivery.api;

import io.temporal.activity.ActivityInterface;

/**
 * The delivery step as Temporal activities on task queue "delivery" (types DeliverySchedule, DeliveryCancel); Ordering's
 * workflow keeps a copy. No courier is a non-retryable failure of type {@code DeliveryFailed}.
 */
@ActivityInterface(namePrefix = "Delivery")
public interface DeliveryActivities {

    String FAILED = "DeliveryFailed";

    void schedule(DeliveryRequest request);

    void cancel(DeliveryRequest request);
}
