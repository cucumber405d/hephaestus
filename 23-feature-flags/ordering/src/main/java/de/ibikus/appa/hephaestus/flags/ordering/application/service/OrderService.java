package de.ibikus.appa.hephaestus.flags.ordering.application.service;

import de.ibikus.appa.hephaestus.flags.ordering.application.port.in.AvailabilityQuery;
import de.ibikus.appa.hephaestus.flags.ordering.application.port.in.OrderQuery;
import de.ibikus.appa.hephaestus.flags.ordering.application.port.in.PlaceOrderUseCase;
import de.ibikus.appa.hephaestus.flags.ordering.application.port.out.FeatureFlags;
import de.ibikus.appa.hephaestus.flags.ordering.application.port.out.InventoryPort;
import de.ibikus.appa.hephaestus.flags.ordering.application.port.out.OrderRepository;
import de.ibikus.appa.hephaestus.flags.ordering.domain.Customer;
import de.ibikus.appa.hephaestus.flags.ordering.domain.IntakePausedException;
import de.ibikus.appa.hephaestus.flags.ordering.domain.InvalidValueException;
import de.ibikus.appa.hephaestus.flags.ordering.domain.Order;
import de.ibikus.appa.hephaestus.flags.ordering.domain.OrderLine;
import de.ibikus.appa.hephaestus.flags.ordering.domain.OrderNotFoundException;
import de.ibikus.appa.hephaestus.flags.ordering.domain.OrderStatus;
import de.ibikus.appa.hephaestus.flags.ordering.domain.StockShortageException;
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
    private final FeatureFlags flags;
    private final Clock clock;

    public OrderService(InventoryPort inventory, OrderRepository orders, FeatureFlags flags, Clock clock) {
        this.inventory = inventory;
        this.orders = orders;
        this.flags = flags;
        this.clock = clock;
    }

    /**
     * Deliberately not @Transactional: the remote call must not hold a database transaction (and a pooled
     * connection) open while waiting for Inventory. If saving fails after a successful reservation, the
     * reservation is orphaned; releasing it reliably is what the outbox and sagas of subproject 10 are for. A client
     * that retries with the same Idempotency-Key picks that reservation up again instead of making a second one.
     */
    @Override
    public Order place(Customer customer, List<OrderLine> lines, Optional<String> idempotencyKey) {
        // Flags first: a paused intake asks nobody, a lines limit is checked before any remote call
        if (!flags.orderIntakeOpen(customer)) {
            throw new IntakePausedException();
        }
        Order.requireValidLines(lines);
        var limit = Math.min(flags.maxOrderLines(customer), Order.MAX_LINES);
        if (lines.size() > limit) {
            throw new InvalidValueException("An order needs 1.." + limit + " lines");
        }
        // The same SKU twice counts once, quantities added up (Inventory does the same; one line per SKU here)
        Map<String, Integer> merged = new TreeMap<>();
        lines.forEach(line -> merged.merge(line.sku(), line.quantity(), Integer::sum));
        var normalized = merged.entrySet().stream()
                .map(entry -> new OrderLine(entry.getKey(), entry.getValue()))
                .toList();
        var orderId = idempotencyKey.map(key -> orderIdFor(key, normalized)).orElseGet(UUID::randomUUID);
        // A repeat of a stored request is answered from the database: Inventory is not asked again
        var stored = idempotencyKey.isPresent() ? orders.findById(orderId) : Optional.<Order>empty();
        if (stored.isPresent()) {
            return stored.get();
        }
        if (flags.stockPrecheck(customer)) {
            precheck(normalized);
        }
        var reservationId = inventory.reserve(orderId, normalized);
        var order = new Order(orderId, OrderStatus.CONFIRMED, normalized, reservationId, clock.instant());
        // A concurrent repeat may have stored it first: then that order is the answer
        return orders.insertOrGet(order);
    }

    /**
     * The same key and lines give the same order id (a name-based UUID, version 3): a repeat reserves under
     * the order id Inventory already knows (Inventory is idempotent per order id, so nothing is reserved twice) and
     * finds the stored order. The same key with other lines is another order, not an error: 02 keeps a key table
     * and answers 422 instead. Each part is length-prefixed, so no two different inputs give the same text.
     */
    static UUID orderIdFor(String key, List<OrderLine> lines) {
        var canonical = new StringBuilder("order");
        canonical.append('\n').append(key.length()).append(':').append(key);
        lines.forEach(
                line -> canonical.append('\n').append(line.sku()).append(':').append(line.quantity()));
        return UUID.nameUUIDFromBytes(canonical.toString().getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public boolean stockPrecheck(Customer customer) {
        return flags.stockPrecheck(customer);
    }

    /**
     * The release toggle's new path: one stock read per line before reserving, so the answer names every short SKU,
     * not only the first one the reservation meets. Costs a read per line on Inventory; a race between this check and
     * the reservation still ends in the reservation's own 409.
     */
    private void precheck(List<OrderLine> lines) {
        var shortSkus = lines.stream()
                .filter(line -> inventory.available(line.sku()) < line.quantity())
                .map(OrderLine::sku)
                .sorted()
                .toList();
        if (!shortSkus.isEmpty()) {
            throw new StockShortageException(shortSkus);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Order get(UUID id) {
        return orders.findById(id).orElseThrow(() -> new OrderNotFoundException("Order " + id + " not found"));
    }

    @Override
    public int available(String sku) {
        return inventory.available(sku);
    }
}
