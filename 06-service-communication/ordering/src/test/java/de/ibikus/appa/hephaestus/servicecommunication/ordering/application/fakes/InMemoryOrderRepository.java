package de.ibikus.appa.hephaestus.servicecommunication.ordering.application.fakes;

import de.ibikus.appa.hephaestus.servicecommunication.ordering.application.port.out.OrderRepository;
import de.ibikus.appa.hephaestus.servicecommunication.ordering.domain.Order;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;

public class InMemoryOrderRepository implements OrderRepository {

    private final Map<UUID, Order> orders = new ConcurrentHashMap<>();
    private boolean failNextInsert;
    private UnaryOperator<Order> race;

    @Override
    public Order insertOrGet(Order order) {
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
        return previous == null ? order : previous;
    }

    @Override
    public Optional<Order> findById(UUID id) {
        return Optional.ofNullable(orders.get(id));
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
