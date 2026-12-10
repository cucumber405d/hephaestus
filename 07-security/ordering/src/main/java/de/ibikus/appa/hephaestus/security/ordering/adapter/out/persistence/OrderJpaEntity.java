package de.ibikus.appa.hephaestus.security.ordering.adapter.out.persistence;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/** "order" is an SQL keyword; the table is purchase_order. */
@Entity
@Table(name = "purchase_order")
class OrderJpaEntity implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "customer_id", nullable = false, length = 64)
    private String customerId;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(name = "reservation_id", nullable = false)
    private UUID reservationId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "order_line", joinColumns = @JoinColumn(name = "order_id"))
    private List<OrderLineEmbeddable> lines = new ArrayList<>();

    /**
     * New until loaded or persisted: save() then persists (an INSERT that fails on an existing id) instead of
     * merging over the stored row, which a concurrent repeat of the same request would otherwise do.
     */
    @Transient
    private boolean isNew = true;

    protected OrderJpaEntity() {}

    OrderJpaEntity(
            UUID id,
            String customerId,
            String status,
            UUID reservationId,
            Instant createdAt,
            List<OrderLineEmbeddable> lines) {
        this.id = id;
        this.customerId = customerId;
        this.status = status;
        this.reservationId = reservationId;
        this.createdAt = createdAt;
        this.lines = new ArrayList<>(lines);
    }

    @Override
    public UUID getId() {
        return id;
    }

    String getCustomerId() {
        return customerId;
    }

    String getStatus() {
        return status;
    }

    UUID getReservationId() {
        return reservationId;
    }

    Instant getCreatedAt() {
        return createdAt;
    }

    List<OrderLineEmbeddable> getLines() {
        return lines;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        isNew = false;
    }
}
