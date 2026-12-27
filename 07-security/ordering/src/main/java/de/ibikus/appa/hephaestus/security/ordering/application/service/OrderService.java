package de.ibikus.appa.hephaestus.security.ordering.application.service;

import de.ibikus.appa.hephaestus.security.ordering.application.port.in.AvailabilityQuery;
import de.ibikus.appa.hephaestus.security.ordering.application.port.in.OrderQuery;
import de.ibikus.appa.hephaestus.security.ordering.application.port.in.PlaceOrderUseCase;
import de.ibikus.appa.hephaestus.security.ordering.application.port.out.AuditTrail;
import de.ibikus.appa.hephaestus.security.ordering.application.port.out.InventoryPort;
import de.ibikus.appa.hephaestus.security.ordering.application.port.out.OrderRepository;
import de.ibikus.appa.hephaestus.security.ordering.domain.AuditEntry;
import de.ibikus.appa.hephaestus.security.ordering.domain.AuditEntry.Action;
import de.ibikus.appa.hephaestus.security.ordering.domain.Order;
import de.ibikus.appa.hephaestus.security.ordering.domain.OrderLine;
import de.ibikus.appa.hephaestus.security.ordering.domain.OrderNotFoundException;
import de.ibikus.appa.hephaestus.security.ordering.domain.OrderStatus;
import de.ibikus.appa.hephaestus.security.ordering.domain.Requester;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService implements PlaceOrderUseCase, OrderQuery, AvailabilityQuery {

    private final InventoryPort inventory;
    private final OrderRepository orders;
    private final AuditTrail audit;
    private final Clock clock;

    public OrderService(InventoryPort inventory, OrderRepository orders, AuditTrail audit, Clock clock) {
        this.inventory = inventory;
        this.orders = orders;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * Deliberately not @Transactional: the remote call must not hold a database transaction (and a pooled
     * connection) open while waiting for Inventory. If saving fails after a successful reservation, the
     * reservation is orphaned; releasing it reliably is what the outbox and sagas of subproject 10 are for. A client
     * that retries with the same Idempotency-Key picks that reservation up again instead of making a second one.
     */
    @Override
    public Order place(String customerId, List<OrderLine> lines, Optional<String> idempotencyKey) {
        // Validate before reserving anything: a rejected order must not leave a reservation behind
        Order.requireValidCustomerId(customerId);
        Order.requireValidLines(lines);
        // The same SKU twice counts once, quantities added up (Inventory does the same; one line per SKU here)
        Map<String, Integer> merged = new TreeMap<>();
        lines.forEach(line -> merged.merge(line.sku(), line.quantity(), Integer::sum));
        var normalized = merged.entrySet().stream()
                .map(entry -> new OrderLine(entry.getKey(), entry.getValue()))
                .toList();
        var orderId = idempotencyKey
                .map(key -> orderIdFor(customerId, key, normalized))
                .orElseGet(UUID::randomUUID);
        // A repeat of a stored request is answered from the database: Inventory is not asked again
        var stored = idempotencyKey.isPresent() ? orders.findById(orderId) : Optional.<Order>empty();
        if (stored.isPresent()) {
            return ownedBy(customerId, stored.get());
        }
        var reservationId = inventory.reserve(orderId, normalized);
        var order = new Order(orderId, customerId, OrderStatus.CONFIRMED, normalized, reservationId, clock.instant());
        // A concurrent repeat may have stored it first: then that order is the answer
        var entry = new AuditEntry(order.createdAt(), customerId, Action.ORDER_PLACED, orderId);
        return ownedBy(customerId, orders.insertOrGet(order, entry));
    }

    /**
     * The customer is part of the hashed order id, so this can only fail if somebody finds a second preimage of MD5.
     * Then it is an error of the server, not an answer with somebody else's order.
     */
    private static Order ownedBy(String customerId, Order order) {
        if (!order.customerId().equals(customerId)) {
            throw new IllegalStateException("Order " + order.id() + " belongs to another customer");
        }
        return order;
    }

    /**
     * The same the customer, key and lines give the same order id (a name-based UUID, version 3): a repeat reserves under
     * the order id Inventory already knows (Inventory is idempotent per order id, so nothing is reserved twice) and
     * finds the stored order. The same key with other lines is another order, not an error: 02 keeps a key table
     * and answers 422 instead. Each part is length-prefixed, so no two different inputs give the same text.
     */
    static UUID orderIdFor(String customerId, String key, List<OrderLine> lines) {
        var canonical = new StringBuilder("order");
        canonical.append('\n').append(customerId.length()).append(':').append(customerId);
        canonical.append('\n').append(key.length()).append(':').append(key);
        lines.forEach(
                line -> canonical.append('\n').append(line.sku()).append(':').append(line.quantity()));
        return UUID.nameUUIDFromBytes(canonical.toString().getBytes(StandardCharsets.UTF_8));
    }

    @Override
    @Transactional
    public Order get(UUID id, Requester requester) {
        var order = orders.findById(id)
                .filter(requester::mayRead)
                .orElseThrow(() -> new OrderNotFoundException("Order " + id + " not found"));
        if (!order.customerId().equals(requester.subject())) {
            audit.append(new AuditEntry(clock.instant(), requester.subject(), Action.FOREIGN_ORDER_READ, id));
        }
        return order;
    }

    @Override
    public int available(String sku) {
        return inventory.available(sku);
    }
}
