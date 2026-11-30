package de.ibikus.appa.hephaestus.wf.payment.application;

import de.ibikus.appa.hephaestus.wf.payment.domain.Outcome;
import java.math.BigDecimal;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Payment's use cases: each call is one local transaction, safe to repeat (Temporal retries activities). */
@Service
public class PaymentService {

    private static final Logger LOG = LoggerFactory.getLogger(PaymentService.class);

    private final PaymentLedger ledger;

    public PaymentService(PaymentLedger ledger) {
        this.ledger = ledger;
    }

    @Transactional
    public Outcome reserve(UUID orderId, String customerId, BigDecimal amount) {
        var outcome = ledger.reserve(orderId, customerId, amount);
        LOG.info("Payment {} for order {} ({} EUR)", outcome, orderId, amount);
        return outcome;
    }

    @Transactional
    public void refund(UUID orderId, String customerId) {
        var refunded = ledger.refund(orderId, customerId);
        LOG.info("Refund for order {}: {}", orderId, refunded ? "money given back" : "nothing reserved");
    }
}
