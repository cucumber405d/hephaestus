package de.ibikus.appa.hephaestus.wf.ordering.workflow;

import de.ibikus.appa.hephaestus.wf.ordering.workflow.participants.Line;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

/** Everything the workflow needs, fixed at its start (it must not read configuration itself). */
public record OrderInput(
        UUID orderId,
        String customerId,
        BigDecimal amount,
        List<Line> lines,
        Duration reminderAfter,
        Duration autoCloseAfter) {}
