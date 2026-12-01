package de.ibikus.appa.hephaestus.wf.payment.api;

import java.math.BigDecimal;
import java.util.UUID;

/** What the workflow sends for the payment step and its compensation. */
public record PaymentRequest(UUID orderId, String customerId, BigDecimal amount) {}
