package de.ibikus.appa.hephaestus.security.ordering.adapter.out.persistence;

import de.ibikus.appa.hephaestus.security.ordering.application.port.out.AuditTrail;
import de.ibikus.appa.hephaestus.security.ordering.application.port.out.OrderRepository;
import de.ibikus.appa.hephaestus.security.ordering.domain.AuditEntry;
import de.ibikus.appa.hephaestus.security.ordering.domain.Order;
import de.ibikus.appa.hephaestus.security.ordering.domain.OrderLine;
import de.ibikus.appa.hephaestus.security.ordering.domain.OrderStatus;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

@Repository
class JpaOrderRepository implements OrderRepository {

    private final OrderSpringDataRepository repository;

    private final AuditTrail audit;
    private final TransactionOperations transactions;

    JpaOrderRepository(
            OrderSpringDataRepository repository, AuditTrail audit, PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.audit = audit;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /**
     * One short transaction for the order and its audit entry: only the two inserts hold a connection.
     * The entity is always new (Persistable), so this is an INSERT, never a merge over a stored order.
     */
    @Override
    public Order insertOrGet(Order order, AuditEntry entry) {
        try {
            // tag::audit[]
            transactions.executeWithoutResult(transaction -> {
                repository.saveAndFlush(entity(order));
                audit.append(entry);
            });
            // end::audit[]
            return order;
        } catch (DataIntegrityViolationException e) {
            // The id is taken: a concurrent repeat of the same request stored its order first
            return findById(order.id()).orElseThrow(() -> e);
        }
    }

    private static OrderJpaEntity entity(Order order) {
        return new OrderJpaEntity(
                order.id(),
                order.customerId(),
                order.status().name(),
                order.reservationId(),
                order.createdAt(),
                order.lines().stream()
                        .map(line -> new OrderLineEmbeddable(line.sku(), line.quantity()))
                        .toList());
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
