package de.ibikus.appa.hephaestus.flags.ordering.application.port.in;

import de.ibikus.appa.hephaestus.flags.ordering.domain.Customer;
import de.ibikus.appa.hephaestus.flags.ordering.domain.Order;
import de.ibikus.appa.hephaestus.flags.ordering.domain.OrderLine;
import java.util.List;
import java.util.Optional;

public interface PlaceOrderUseCase {

    default Order place(List<OrderLine> lines) {
        return place(Customer.of(null, null), lines, Optional.empty());
    }

    default Order place(List<OrderLine> lines, Optional<String> idempotencyKey) {
        return place(Customer.of(null, null), lines, idempotencyKey);
    }

    /**
     * With an idempotency key, a repeat of the same request (same key and lines) returns the same order instead of
     * placing a second one: a client may retry after a timeout or a 503 without reserving twice.
     */
    Order place(Customer customer, List<OrderLine> lines, Optional<String> idempotencyKey);

    /** Whether this customer's orders go through the stock precheck (the flag's value, for the response header). */
    boolean stockPrecheck(Customer customer);
}
