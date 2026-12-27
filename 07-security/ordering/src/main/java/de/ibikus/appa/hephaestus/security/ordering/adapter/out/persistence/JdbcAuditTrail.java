package de.ibikus.appa.hephaestus.security.ordering.adapter.out.persistence;

import de.ibikus.appa.hephaestus.security.ordering.application.port.out.AuditTrail;
import de.ibikus.appa.hephaestus.security.ordering.domain.AuditEntry;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Plain SQL, not JPA: an entry is inserted once and never loaded, changed or removed (V2__audit.sql). */
@Repository
class JdbcAuditTrail implements AuditTrail {

    private final JdbcClient jdbc;

    JdbcAuditTrail(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Joins the transaction of the caller. */
    @Override
    public void append(AuditEntry entry) {
        jdbc.sql("insert into audit_entry (at, actor, action, order_id) values (?, ?, ?, ?)")
                .params(
                        entry.at().atOffset(ZoneOffset.UTC),
                        entry.actor(),
                        entry.action().name(),
                        entry.orderId())
                .update();
    }
}
