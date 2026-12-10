package de.ibikus.appa.hephaestus.servicecommunication.ordering.application.port.in;

import de.ibikus.appa.hephaestus.servicecommunication.ordering.domain.Order;
import de.ibikus.appa.hephaestus.servicecommunication.ordering.domain.OrderLine;
import java.util.List;
import java.util.Optional;

public interface PlaceOrderUseCase {

    default Order place(List<OrderLine> lines) {
        return place(lines, Optional.empty());
    }

    /**
     * With an idempotency key, a repeat of the same request (same key and lines) returns the same order instead of
     * placing a second one: a client may retry after a timeout or a 503 without reserving twice.
     */
    Order place(List<OrderLine> lines, Optional<String> idempotencyKey);
}
