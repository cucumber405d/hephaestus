package de.ibikus.appa.hephaestus.wf.inventory.application;

import de.ibikus.appa.hephaestus.wf.inventory.domain.Reservation;
import de.ibikus.appa.hephaestus.wf.inventory.domain.Want;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Inventory's use cases: each call is one local transaction, safe to repeat (Temporal retries activities). */
@Service
public class StockService {

    private static final Logger LOG = LoggerFactory.getLogger(StockService.class);

    private final StockLedger ledger;

    public StockService(StockLedger ledger) {
        this.ledger = ledger;
    }

    @Transactional
    public Reservation reserve(UUID orderId, List<Want> wants) {
        var reservation = ledger.reserve(orderId, wants);
        LOG.info("Stock {} for order {}", reservation.outcome(), orderId);
        return reservation;
    }

    @Transactional
    public void release(UUID orderId) {
        var released = ledger.release(orderId);
        LOG.info("Release for order {}: {}", orderId, released ? "stock given back" : "nothing reserved");
    }
}
