package de.ibikus.appa.hephaestus.wf.delivery.adapter.out.persistence;

import de.ibikus.appa.hephaestus.wf.delivery.application.DeliveryLedger;
import de.ibikus.appa.hephaestus.wf.delivery.domain.Outcome;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Delivery rules on JDBC (copied from 10): one delivery per order; a cancelled order is never scheduled afterwards. */
@Component
class JdbcDeliveryLedger implements DeliveryLedger {

    private final JdbcClient jdbc;

    JdbcDeliveryLedger(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Outcome schedule(UUID orderId, String customerId, boolean courierAvailable) {
        var previous = status(orderId);
        if (previous.isPresent()) {
            return switch (previous.get()) {
                case "SCHEDULED" -> Outcome.SCHEDULED;
                case "CANCELLED" -> Outcome.BLOCKED;
                default -> Outcome.FAILED;
            };
        }
        var outcome = courierAvailable ? Outcome.SCHEDULED : Outcome.FAILED;
        record(orderId, customerId, outcome.name());
        return outcome;
    }

    /** Cancels a scheduled delivery, or remembers the cancellation if the schedule has not arrived yet. */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void cancel(UUID orderId, String customerId) {
        if (status(orderId).isEmpty()) {
            record(orderId, customerId, "CANCELLED");
            return;
        }
        jdbc.sql("update delivery set status = 'CANCELLED', updated_at = ? where order_id = ? and status = 'SCHEDULED'")
                .params(Timestamp.from(Instant.now()), orderId)
                .update();
    }

    @Override
    public Optional<String> status(UUID orderId) {
        return jdbc.sql("select status from delivery where order_id = ?")
                .param(orderId)
                .query(String.class)
                .optional();
    }

    private void record(UUID orderId, String customerId, String status) {
        jdbc.sql("insert into delivery (order_id, customer_id, status, updated_at) values (?, ?, ?, ?)")
                .params(orderId, customerId, status, Timestamp.from(Instant.now()))
                .update();
    }
}
