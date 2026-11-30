package de.ibikus.appa.hephaestus.wf.delivery.application;

import de.ibikus.appa.hephaestus.wf.delivery.domain.Outcome;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Delivery's use cases: each call is one local transaction, safe to repeat (Temporal retries activities). */
@Service
public class DeliveryService {

    private static final Logger LOG = LoggerFactory.getLogger(DeliveryService.class);

    private final DeliveryLedger ledger;

    public DeliveryService(DeliveryLedger ledger) {
        this.ledger = ledger;
    }

    @Transactional
    public Outcome schedule(UUID orderId, String customerId, boolean courierAvailable) {
        var outcome = ledger.schedule(orderId, customerId, courierAvailable);
        LOG.info("Delivery {} for order {}", outcome, orderId);
        return outcome;
    }

    @Transactional
    public void cancel(UUID orderId, String customerId) {
        ledger.cancel(orderId, customerId);
        LOG.info("Delivery of order {} cancelled", orderId);
    }
}
