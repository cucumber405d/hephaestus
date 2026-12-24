package de.ibikus.appa.hephaestus.advisor.assistant.adapter.out.postgres;

import de.ibikus.appa.hephaestus.advisor.assistant.application.port.out.Proposals;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Proposal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcProposals implements Proposals {

    private final JdbcClient jdbc;

    JdbcProposals(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A confirmed proposal stays confirmed: a slower confirmation of the same must not open it again. */
    @Override
    public void save(Proposal proposal) {
        jdbc.sql("""
                        insert into proposal (id, conversation_id, item_id, name, quantity, price, expires_at, state)
                        values (:id, :conversation, :item, :name, :quantity, :price, :expires, :state)
                        on conflict (id) do update set state = excluded.state where proposal.state <> 'CONFIRMED'
                        """)
                .param("id", proposal.id())
                .param("conversation", proposal.conversationId())
                .param("item", proposal.itemId())
                .param("name", proposal.name())
                .param("quantity", proposal.quantity())
                .param("price", proposal.price())
                .param("expires", proposal.expiresAt().atOffset(ZoneOffset.UTC))
                .param("state", proposal.state().name())
                .update();
    }

    @Override
    public Optional<Proposal> find(UUID id) {
        return jdbc.sql("select * from proposal where id = :id")
                .param("id", id)
                .query((row, number) -> new Proposal(
                        row.getObject("id", UUID.class),
                        row.getObject("conversation_id", UUID.class),
                        row.getString("item_id"),
                        row.getString("name"),
                        row.getInt("quantity"),
                        row.getBigDecimal("price"),
                        row.getObject("expires_at", OffsetDateTime.class).toInstant(),
                        Proposal.State.valueOf(row.getString("state"))))
                .optional();
    }
}
