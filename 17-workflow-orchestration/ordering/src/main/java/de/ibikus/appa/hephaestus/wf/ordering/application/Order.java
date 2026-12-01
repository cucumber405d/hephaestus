package de.ibikus.appa.hephaestus.wf.ordering.application;

import de.ibikus.appa.hephaestus.wf.ordering.domain.OrderLine;
import de.ibikus.appa.hephaestus.wf.ordering.domain.Status;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** An order as the API shows it. */
public record Order(
        UUID id,
        String customerId,
        Status status,
        BigDecimal amount,
        String reason,
        List<OrderLine> lines,
        Instant createdAt) {}
