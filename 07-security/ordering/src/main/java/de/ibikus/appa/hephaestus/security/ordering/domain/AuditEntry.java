package de.ibikus.appa.hephaestus.security.ordering.domain;

import java.time.Instant;
import java.util.UUID;

/** One line of the audit trail: who did what to which order, and when. */
public record AuditEntry(Instant at, String actor, Action action, UUID orderId) {

    public enum Action {
        ORDER_PLACED,
        /** An admin opened the order of somebody else. Reading one's own order is not worth an entry. */
        FOREIGN_ORDER_READ
    }
}
