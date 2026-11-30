package de.ibikus.appa.hephaestus.wf.ordering.adapter.out.persistence;

import de.ibikus.appa.hephaestus.wf.ordering.application.HistoryEntry;
import de.ibikus.appa.hephaestus.wf.ordering.application.Order;
import de.ibikus.appa.hephaestus.wf.ordering.application.Orders;
import de.ibikus.appa.hephaestus.wf.ordering.domain.OrderLine;
import de.ibikus.appa.hephaestus.wf.ordering.domain.Status;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcOrders implements Orders {

    private static final String COLUMNS = "id, customer_id, status, amount, reason, created_at";

    private final JdbcClient jdbc;

    JdbcOrders(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Order insertOrGet(Order order, String idempotencyKey) {
        var inserted = jdbc.sql("""
                        insert into purchase_order
                            (id, customer_id, status, amount, reason, idempotency_key, created_at, updated_at)
                        values (?, ?, ?, ?, null, ?, ?, ?)
                        on conflict (idempotency_key) do nothing""")
                .params(
                        order.id(),
                        order.customerId(),
                        order.status().name(),
                        order.amount(),
                        idempotencyKey,
                        Timestamp.from(order.createdAt()),
                        Timestamp.from(order.createdAt()))
                .update();
        if (inserted == 0) {
            return jdbc.sql("select " + COLUMNS + " from purchase_order where idempotency_key = ?")
                    .param(idempotencyKey)
                    .query(this::order)
                    .single();
        }
        for (var line : order.lines()) {
            jdbc.sql("insert into order_line (order_id, sku, quantity) values (?, ?, ?)")
                    .params(order.id(), line.sku(), line.quantity())
                    .update();
        }
        return order;
    }

    @Override
    public Optional<Order> find(UUID id) {
        return jdbc.sql("select " + COLUMNS + " from purchase_order where id = ?")
                .param(id)
                .query(this::order)
                .optional();
    }

    @Override
    public void record(UUID id, Status status, String entry, Instant at) {
        var reason = status == Status.REJECTED || status == Status.CANCELLED ? entry : null;
        jdbc.sql("update purchase_order set status = ?, reason = coalesce(?, reason), updated_at = ? where id = ?")
                .params(status.name(), reason, Timestamp.from(at), id)
                .update();
        note(id, entry, at);
    }

    @Override
    public boolean markCancelRequested(UUID id, Instant at) {
        return jdbc.sql(
                                "update purchase_order set cancel_requested_at = ? where id = ? and cancel_requested_at is null")
                        .params(Timestamp.from(at), id)
                        .update()
                == 1;
    }

    @Override
    public void note(UUID id, String entry, Instant at) {
        jdbc.sql("insert into order_history (order_id, at, entry) values (?, ?, ?)")
                .params(id, Timestamp.from(at), entry)
                .update();
    }

    @Override
    public List<HistoryEntry> historyOf(UUID id) {
        return jdbc.sql("select at, entry from order_history where order_id = ? order by id")
                .param(id)
                .query((rs, n) -> new HistoryEntry(rs.getTimestamp("at").toInstant(), rs.getString("entry")))
                .list();
    }

    @Override
    public List<Order> pendingCreatedBefore(Instant before) {
        return jdbc.sql("select " + COLUMNS + " from purchase_order where status = 'PENDING' and created_at < ?")
                .param(Timestamp.from(before))
                .query(this::order)
                .list();
    }

    @Override
    public int confirmedBefore(Instant before) {
        return jdbc.sql("select count(*) from purchase_order where status = 'CONFIRMED' and updated_at < ?")
                .param(Timestamp.from(before))
                .query(Integer.class)
                .single();
    }

    @Override
    public void digest(Instant at, int waiting) {
        jdbc.sql("insert into digest (at, waiting) values (?, ?)")
                .params(Timestamp.from(at), waiting)
                .update();
    }

    @Override
    public List<Digest> digests() {
        return jdbc.sql("select at, waiting from digest order by id")
                .query((rs, n) -> new Digest(rs.getTimestamp("at").toInstant(), rs.getInt("waiting")))
                .list();
    }

    private Order order(ResultSet rs, int row) throws SQLException {
        var id = rs.getObject("id", UUID.class);
        var lines = jdbc.sql("select sku, quantity from order_line where order_id = ? order by sku")
                .param(id)
                .query((l, n) -> new OrderLine(l.getString("sku"), l.getInt("quantity")))
                .list();
        return new Order(
                id,
                rs.getString("customer_id"),
                Status.valueOf(rs.getString("status")),
                rs.getBigDecimal("amount"),
                rs.getString("reason"),
                lines,
                rs.getTimestamp("created_at").toInstant());
    }
}
