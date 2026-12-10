package de.ibikus.appa.hephaestus.contracts.ordering.ordering.internal;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Inside Ordering: a quoted custom order was accepted. Kept by the event publication registry (the outbox) until
 * {@link RequestRelay} has handed the Avro {@code WorkOrderRequest} to Kafka.
 */
record WorkOrderRequestedEvent(
        UUID orderId,
        String material,
        int quantity,
        String quoteId,
        long priceCents,
        @Nullable Instant acceptedAt) {}
