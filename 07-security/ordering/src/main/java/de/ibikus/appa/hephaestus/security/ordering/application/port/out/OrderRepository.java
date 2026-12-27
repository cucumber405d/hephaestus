package de.ibikus.appa.hephaestus.security.ordering.application.port.out;

import de.ibikus.appa.hephaestus.security.ordering.domain.AuditEntry;
import de.ibikus.appa.hephaestus.security.ordering.domain.Order;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository {

    /**
     * Inserts the order together with its audit entry, both or neither, or returns the order already stored under its
     * id (a concurrent repeat of the request); then nothing is written.
     */
    Order insertOrGet(Order order, AuditEntry entry);

    Optional<Order> findById(UUID id);
}
