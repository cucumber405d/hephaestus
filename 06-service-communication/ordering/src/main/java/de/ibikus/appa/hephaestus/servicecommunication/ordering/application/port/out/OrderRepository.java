package de.ibikus.appa.hephaestus.servicecommunication.ordering.application.port.out;

import de.ibikus.appa.hephaestus.servicecommunication.ordering.domain.Order;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository {

    /** Inserts the order, or returns the one already stored under its id (a concurrent repeat of the request). */
    Order insertOrGet(Order order);

    Optional<Order> findById(UUID id);
}
