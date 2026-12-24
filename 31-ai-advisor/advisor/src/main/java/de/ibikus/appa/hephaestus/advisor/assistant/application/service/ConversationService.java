package de.ibikus.appa.hephaestus.advisor.assistant.application.service;

import de.ibikus.appa.hephaestus.advisor.assistant.LimitProperties;
import de.ibikus.appa.hephaestus.advisor.assistant.application.port.out.Brain;
import de.ibikus.appa.hephaestus.advisor.assistant.application.port.out.Conversations;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Answer;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.AnswerNotFoundException;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.BudgetExhaustedException;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.History;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.Executor;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Memory and budget of the conversations. */
@Service
public class ConversationService {

    /** So many messages the model gets word for word; older ones become part of the summary. */
    static final int VERBATIM = 6;

    private static final Logger LOG = LoggerFactory.getLogger(ConversationService.class);

    private final Conversations conversations;
    private final Brain brain;
    private final LimitProperties limits;
    private final Clock clock;
    private final Executor background;

    ConversationService(
            Conversations conversations, Brain brain, LimitProperties limits, Clock clock, Executor background) {
        this.conversations = conversations;
        this.brain = brain;
        this.limits = limits;
        this.clock = clock;
        this.background = background;
    }

    /**
     * Asked before the model is. A question already under way is not stopped, so the last one may go beyond the limit.
     */
    void requireBudget(UUID conversationId) {
        if (conversations.spentBy(conversationId) >= limits.tokensPerConversation()) {
            throw new BudgetExhaustedException(
                    "This conversation has used up its tokens; please start a new one", null);
        }
        var now = clock.instant().atOffset(ZoneOffset.UTC);
        var midnight = now.truncatedTo(ChronoUnit.DAYS);
        if (conversations.spentSince(midnight.toInstant()) >= limits.tokensPerDay()) {
            throw new BudgetExhaustedException(
                    "The assistant has used up its tokens for today", Duration.between(now, midnight.plusDays(1)));
        }
    }

    void spend(UUID conversationId, int tokens) {
        if (tokens > 0) {
            conversations.spend(conversationId, tokens, clock.instant());
        }
    }

    History history(UUID conversationId) {
        return conversations.recent(conversationId).history();
    }

    void remember(UUID conversationId, String question, Answer answer) {
        conversations.add(conversationId, question, answer, clock.instant());
        background.execute(() -> summarise(conversationId));
    }

    /** The customer already has the answer. If this fails, the next question carries the messages in full. */
    private void summarise(UUID conversationId) {
        try {
            var recent = conversations.recent(conversationId);
            int old = recent.messages().size() - VERBATIM;
            if (old <= 0) {
                return;
            }
            var leaving =
                    new Conversations.Recent(recent.summary(), recent.messages().subList(0, old));
            var summary = brain.summarise(leaving.history());
            spend(conversationId, summary.tokens());
            if (!summary.value().isBlank()) {
                conversations.summarise(
                        conversationId,
                        summary.value(),
                        leaving.messages().getLast().number());
            }
        } catch (RuntimeException e) {
            LOG.warn("The conversation is not summarised: {}", e.toString());
        }
    }

    public void rate(UUID answerId, boolean helpful, @Nullable String comment) {
        if (!conversations.rate(answerId, helpful, comment)) {
            throw new AnswerNotFoundException(answerId);
        }
    }
}
