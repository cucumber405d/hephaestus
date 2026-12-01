package de.ibikus.appa.hephaestus.wf.delivery.api;

import java.util.UUID;

/** What the workflow sends for the delivery step and its compensation. */
public record DeliveryRequest(UUID orderId, String customerId) {}
