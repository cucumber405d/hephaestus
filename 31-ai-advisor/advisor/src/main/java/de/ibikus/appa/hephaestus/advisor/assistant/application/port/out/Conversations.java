package de.ibikus.appa.hephaestus.advisor.assistant.application.port.out;

import de.ibikus.appa.hephaestus.advisor.assistant.domain.Answer;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.History;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** What was said, what it has cost and what the customers thought of it. */
public interface Conversations {

    /** Messages a summary does not cover yet, oldest first. {@code number} grows with each message. */
    record Numbered(long number, History.Message message) {}

    record Recent(String summary, List<Numbered> messages) {

        public History history() {
            return new History(summary, messages.stream().map(Numbered::message).toList());
        }
    }

    Recent recent(UUID conversationId);

    /** Records question and answer for the next question and for the evaluation later. */
    void add(UUID conversationId, String question, Answer answer, Instant at);

    /** Unless a summary that reaches further has been written meanwhile. */
    void summarise(UUID conversationId, String summary, long upTo);

    void spend(UUID conversationId, int tokens, Instant at);

    long spentBy(UUID conversationId);

    long spentSince(Instant start);

    /** @return false when there is no such answer */
    boolean rate(UUID answerId, boolean helpful, @Nullable String comment);
}
