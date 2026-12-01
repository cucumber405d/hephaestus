package de.ibikus.appa.hephaestus.wf.ordering.workflow.participants;

import java.util.List;
import java.util.UUID;

/** What the workflow sends for the stock step and its compensation. */
public record StockRequest(UUID orderId, List<Line> lines) {}
