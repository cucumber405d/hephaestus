package de.ibikus.appa.hephaestus.wf.payment.application;

import de.ibikus.appa.hephaestus.wf.payment.domain.Outcome;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/** Accounts and per-order reservations. Calls run inside the caller's transaction. */
public interface PaymentLedger {

    /** One reservation per order; repeated calls return the first answer. */
    Outcome reserve(UUID orderId, String customerId, BigDecimal amount);

    /** Gives a reserved amount back; before any reservation it remembers the refund. True when money came back. */
    boolean refund(UUID orderId, String customerId);

    Optional<String> status(UUID orderId);

    BigDecimal reserved(String customerId);
}
