package de.ibikus.appa.hephaestus.security.ordering.application.port.out;

import de.ibikus.appa.hephaestus.security.ordering.domain.AuditEntry;

/** The audit trail for actions that change nothing else; an order brings its entry along (OrderRepository). */
public interface AuditTrail {

    void append(AuditEntry entry);
}
