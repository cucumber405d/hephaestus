package de.ibikus.appa.hephaestus.security.ordering.adapter.out.persistence;

import de.ibikus.appa.hephaestus.security.ordering.application.port.out.OrderRepository;
import de.ibikus.appa.hephaestus.security.ordering.domain.Order;
import de.ibikus.appa.hephaestus.security.ordering.domain.OrderLine;
import de.ibikus.appa.hephaestus.security.ordering.domain.OrderStatus;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

@Repository
class JpaOrderRepository implements OrderRepository {

    private final OrderSpringDataRepository repository;

    JpaOrderRepository(OrderSpringDataRepository repository) {
        this.repository = repository;
    }

    /**
     * saveAndFlush runs in its own short transaction (Spring Data's default): only the insert holds a connection.
     * The entity is always new (Persistable), so this is an INSERT, never a merge over a stored order.
     */
    @Override
    public Order insertOrGet(Order order) {
        try {
            repository.saveAndFlush(new OrderJpaEntity(
                    order.id(),
                    order.customerId(),
                    order.status().name(),
                    order.reservationId(),
                    order.createdAt(),
                    order.lines().stream()
                            .map(line -> new OrderLineEmbeddable(line.sku(), line.quantity()))
                            .toList()));
            return order;
        } catch (DataIntegrityViolationException e) {
            // The id is taken: a concurrent repeat of the same request stored its order first
            return findById(order.id()).orElseThrow(() -> e);
        }
    }

    @Override
    public Optional<Order> findById(UUID id) {
        return repository
                .findById(id)
                .map(entity -> new Order(
                        entity.getId(),
                        entity.getCustomerId(),
                        OrderStatus.valueOf(entity.getStatus()),
                        entity.getLines().stream()
                                .map(line -> new OrderLine(line.getSku(), line.getQuantity()))
                                .toList(),
                        entity.getReservationId(),
                        entity.getCreatedAt()));
    }
}
