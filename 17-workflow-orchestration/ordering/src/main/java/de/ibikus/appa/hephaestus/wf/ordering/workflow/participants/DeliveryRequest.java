package de.ibikus.appa.hephaestus.wf.ordering.workflow.participants;

import java.util.UUID;

/** What the workflow sends for the delivery step and its compensation. */
public record DeliveryRequest(UUID orderId, String customerId) {}
