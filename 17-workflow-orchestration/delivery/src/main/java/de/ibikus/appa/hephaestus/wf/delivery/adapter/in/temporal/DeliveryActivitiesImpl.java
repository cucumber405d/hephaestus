package de.ibikus.appa.hephaestus.wf.delivery.adapter.in.temporal;

import de.ibikus.appa.hephaestus.wf.delivery.adapter.in.admin.Levers;
import de.ibikus.appa.hephaestus.wf.delivery.api.DeliveryActivities;
import de.ibikus.appa.hephaestus.wf.delivery.api.DeliveryRequest;
import de.ibikus.appa.hephaestus.wf.delivery.application.DeliveryService;
import de.ibikus.appa.hephaestus.wf.delivery.domain.Outcome;
import io.temporal.failure.ApplicationFailure;
import org.springframework.stereotype.Component;

/**
 * The worker side of the delivery step. No courier (lever failCustomers) is a non-retryable {@link ApplicationFailure};
 * any other exception is retried. A schedule blocked by an earlier cancel (already compensated) returns quietly.
 */
@Component("deliveryActivities")
class DeliveryActivitiesImpl implements DeliveryActivities {

    private final DeliveryService deliveries;
    private final Levers levers;

    DeliveryActivitiesImpl(DeliveryService deliveries, Levers levers) {
        this.deliveries = deliveries;
        this.levers = levers;
    }

    @Override
    public void schedule(DeliveryRequest request) {
        levers.enter();
        var outcome =
                deliveries.schedule(request.orderId(), request.customerId(), !levers.failsFor(request.customerId()));
        if (outcome == Outcome.FAILED) {
            throw ApplicationFailure.newNonRetryableFailure("no courier in the region", FAILED);
        }
    }

    @Override
    public void cancel(DeliveryRequest request) {
        levers.enter();
        deliveries.cancel(request.orderId(), request.customerId());
    }
}
