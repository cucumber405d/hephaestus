package de.ibikus.appa.hephaestus.contracts.forge.adapter.in.kafka;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import de.ibikus.appa.hephaestus.contracts.events.WorkOrderRequest;
import de.ibikus.appa.hephaestus.contracts.forge.application.QuoteRef;
import de.ibikus.appa.hephaestus.contracts.forge.application.WorkOrders;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The Avro request in Forge's words: since contract 1.2.0 the quote carries the time Ordering accepted the order. */
class WorkOrderIntakeTest {

    final WorkOrders workOrders = mock(WorkOrders.class);
    final WorkOrderIntake intake = new WorkOrderIntake(workOrders);
    final UUID orderId = UUID.randomUUID();

    @Test
    void theAcceptanceTimeReachesTheQuoteCheck() {
        var acceptedAt = Instant.parse("2026-12-10T06:00:00.123Z");

        intake.on(request().setAcceptedAt(acceptedAt).build());

        verify(workOrders).request(orderId, "IRON-01", 2, Optional.of(new QuoteRef("q-1", 6000, acceptedAt)));
    }

    @Test
    void aRequestWithoutAcceptanceTimeIsCheckedAsBefore() {
        intake.on(request().build());

        verify(workOrders).request(orderId, "IRON-01", 2, Optional.of(new QuoteRef("q-1", 6000)));
    }

    private WorkOrderRequest.Builder request() {
        return WorkOrderRequest.newBuilder()
                .setOrderId(orderId.toString())
                .setMaterial("IRON-01")
                .setQuantity(2)
                .setQuoteId("q-1")
                .setPriceCents(6000L);
    }
}
