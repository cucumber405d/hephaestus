package de.ibikus.appa.hephaestus.security.ordering.application.port.in;

import de.ibikus.appa.hephaestus.security.ordering.domain.Order;
import de.ibikus.appa.hephaestus.security.ordering.domain.OrderLine;
import java.util.List;
import java.util.Optional;

public interface PlaceOrderUseCase {

    /** Places an order for the customer identified by the token's subject. */
    default Order place(String customerId, List<OrderLine> lines) {
        return place(customerId, lines, Optional.empty());
    }

    /**
     * With an idempotency key, a repeat of the same request (same customer, key and lines) returns the same order
     * instead of placing a second one: a client may retry after a timeout or a 503 without reserving twice.
     */
    Order place(String customerId, List<OrderLine> lines, Optional<String> idempotencyKey);
}
