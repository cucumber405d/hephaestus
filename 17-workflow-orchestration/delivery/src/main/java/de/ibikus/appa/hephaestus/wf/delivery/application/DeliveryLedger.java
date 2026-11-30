package de.ibikus.appa.hephaestus.wf.delivery.application;

import de.ibikus.appa.hephaestus.wf.delivery.domain.Outcome;
import java.util.Optional;
import java.util.UUID;

/** Deliveries per order. Calls run inside the caller's transaction. */
public interface DeliveryLedger {

    /** One delivery per order; repeated calls return the first outcome. */
    Outcome schedule(UUID orderId, String customerId, boolean courierAvailable);

    /** Cancels a scheduled delivery, or remembers the cancel if the schedule has not arrived yet. */
    void cancel(UUID orderId, String customerId);

    Optional<String> status(UUID orderId);
}
