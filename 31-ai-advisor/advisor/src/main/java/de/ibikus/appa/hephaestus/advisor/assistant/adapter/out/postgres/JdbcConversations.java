package de.ibikus.appa.hephaestus.advisor.assistant.adapter.out.postgres;

import de.ibikus.appa.hephaestus.advisor.assistant.application.port.out.Conversations;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Answer;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.History.Message;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.History.Role;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.ItemFact;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Section;
import java.sql.Types;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
class JdbcConversations implements Conversations {

    private final JdbcClient jdbc;
    private final String model;

    JdbcConversations(JdbcClient jdbc, @Value("${spring.ai.ollama.chat.model}") String model) {
        this.jdbc = jdbc;
        this.model = model;
    }

    @Override
    public Recent recent(UUID conversationId) {
        var summary = jdbc.sql("select summary from conversation where id = :id")
                .param("id", conversationId)
                .query(String.class)
                .optional()
                .orElse("");
        var messages = jdbc.sql("""
                        select m.number, m.role, m.text from message m join conversation c on c.id = m.conversation_id
                        where c.id = :id and m.number > c.summarised_to order by m.number
                        """)
                .param("id", conversationId)
                .query((row, number) -> new Numbered(
                        row.getLong("number"), new Message(Role.valueOf(row.getString("role")), row.getString("text"))))
                .list();
        return new Recent(summary, messages);
    }

    @Override
    @Transactional
    public void add(UUID conversationId, String question, Answer answer, Instant at) {
        jdbc.sql("insert into conversation (id) values (:id) on conflict do nothing")
                .param("id", conversationId)
                .update();
        message(conversationId, Role.CUSTOMER, question);
        message(conversationId, Role.ASSISTANT, answer.text());
        jdbc.sql("""
                        insert into answer (id, at, conversation_id, question, text, sources, items, refused, model)
                        values (:id, :at, :conversation, :question, :text, :sources, :items, :refused, :model)
                        """)
                .param("id", answer.id())
                .param("at", at.atOffset(ZoneOffset.UTC))
                .param("conversation", conversationId)
                .param("question", question)
                .param("text", answer.text())
                .param("sources", answer.sources().stream().map(Section::id).toArray(String[]::new))
                .param("items", answer.items().stream().map(ItemFact::id).toArray(String[]::new))
                .param("refused", answer.refused())
                .param("model", model)
                .update();
    }

    private void message(UUID conversationId, Role role, String text) {
        jdbc.sql("insert into message (conversation_id, role, text) values (:conversation, :role, :text)")
                .param("conversation", conversationId)
                .param("role", role.name())
                .param("text", text)
                .update();
    }

    @Override
    public void summarise(UUID conversationId, String summary, long upTo) {
        jdbc.sql("""
                        update conversation set summary = :summary, summarised_to = :upTo
                        where id = :id and summarised_to < :upTo
                        """)
                .param("id", conversationId)
                .param("summary", summary)
                .param("upTo", upTo)
                .update();
    }

    @Override
    public void spend(UUID conversationId, int tokens, Instant at) {
        jdbc.sql("insert into token_usage (at, conversation_id, tokens) values (:at, :conversation, :tokens)")
                .param("at", at.atOffset(ZoneOffset.UTC))
                .param("conversation", conversationId)
                .param("tokens", tokens)
                .update();
    }

    @Override
    public long spentBy(UUID conversationId) {
        return jdbc.sql("select coalesce(sum(tokens), 0) from token_usage where conversation_id = :id")
                .param("id", conversationId)
                .query(Long.class)
                .single();
    }

    @Override
    public long spentSince(Instant start) {
        return jdbc.sql("select coalesce(sum(tokens), 0) from token_usage where at >= :start")
                .param("start", start.atOffset(ZoneOffset.UTC))
                .query(Long.class)
                .single();
    }

    /** The last opinion counts. */
    @Override
    public boolean rate(UUID answerId, boolean helpful, @Nullable String comment) {
        return jdbc.sql("""
                        insert into feedback (answer_id, helpful, comment)
                        select id, :helpful, :comment from answer where id = :id
                        on conflict (answer_id) do update set helpful = excluded.helpful, comment = excluded.comment
                        """)
                        .param("id", answerId)
                        .param("helpful", helpful)
                        .param("comment", comment, Types.VARCHAR)
                        .update()
                == 1;
    }
}
