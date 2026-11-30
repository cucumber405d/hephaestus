package de.ibikus.appa.hephaestus.es.forge.application;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.es.forge.Containers;
import de.ibikus.appa.hephaestus.es.forge.FakeSupplier;
import de.ibikus.appa.hephaestus.es.forge.Journal;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The supplier delivers less than ordered, or nothing: what came is stock, the work order waits for the rest — the
 * request itself must not fail (it would roll back, be redelivered by Kafka, reorder each time, end on the DLT and
 * leave the customer's order ACCEPTED forever).
 */
@SpringBootTest
@Import({Containers.class, Journal.class})
class ShortDeliveryIT {

    static final String STEEL = "material-STEEL-01";

    @Autowired
    WorkOrders workOrders;

    @Autowired
    Journal journal;

    @DynamicPropertySource
    static void supplier(DynamicPropertyRegistry registry) {
        registry.add("supplier.url", FakeSupplier::url);
    }

    @AfterEach
    void fullDeliveries() {
        FakeSupplier.shortBy = 0;
    }

    @Test
    void aShortDeliveryIsKeptAndTheWorkOrderWaits() {
        var receipts = journal.events(STEEL, "StockReceived");
        FakeSupplier.shortBy = 1;
        var orderId = UUID.randomUUID();

        workOrders.request(orderId, "STEEL-01", 50_000, Optional.empty());

        assertThat(journal.status(orderId)).isEqualTo("WAITING_FOR_MATERIAL");
        assertThat(journal.events(STEEL, "StockReceived")).isEqualTo(receipts + 1);
    }

    @Test
    void nothingDeliveredLeavesTheWorkOrderWaitingWithoutAReceipt() {
        var receipts = journal.events(STEEL, "StockReceived");
        FakeSupplier.shortBy = Integer.MAX_VALUE;
        var orderId = UUID.randomUUID();

        workOrders.request(orderId, "STEEL-01", 100_000, Optional.empty());

        assertThat(journal.status(orderId)).isEqualTo("WAITING_FOR_MATERIAL");
        assertThat(journal.events(STEEL, "StockReceived")).isEqualTo(receipts);
    }
}
