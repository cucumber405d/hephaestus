package de.ibikus.appa.hephaestus.security.ordering.application.fakes;

import de.ibikus.appa.hephaestus.security.ordering.application.port.out.AuditTrail;
import de.ibikus.appa.hephaestus.security.ordering.application.port.out.OrderRepository;
import de.ibikus.appa.hephaestus.security.ordering.domain.AuditEntry;
import de.ibikus.appa.hephaestus.security.ordering.domain.Order;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.UnaryOperator;

public class InMemoryOrderRepository implements OrderRepository, AuditTrail {

    private final Map<UUID, Order> orders = new ConcurrentHashMap<>();
    private final List<AuditEntry> audit = new CopyOnWriteArrayList<>();
    private boolean failNextInsert;
    private UnaryOperator<Order> race;

    @Override
    public Order insertOrGet(Order order, AuditEntry entry) {
        if (failNextInsert) {
            failNextInsert = false;
            throw new IllegalStateException("database unavailable");
        }
        if (race != null) {
            var winner = race.apply(order);
            race = null;
            orders.put(winner.id(), winner);
        }
        var previous = orders.putIfAbsent(order.id(), order);
        if (previous != null) {
            return previous;
        }
        append(entry);
        return order;
    }

    @Override
    public Optional<Order> findById(UUID id) {
        return Optional.ofNullable(orders.get(id));
    }

    @Override
    public void append(AuditEntry entry) {
        audit.add(entry);
    }

    /** The audit trail as "actor ACTION". */
    public List<String> audit() {
        return audit.stream().map(entry -> entry.actor() + " " + entry.action()).toList();
    }

    public int size() {
        return orders.size();
    }

    /** The next insert fails, as if the database went away after the reservation. */
    public void failNextInsert() {
        failNextInsert = true;
    }

    /** Before the next insert, another request stores the order the function makes from it (same id). */
    public void raceNextInsert(UnaryOperator<Order> winner) {
        race = winner;
    }
}
