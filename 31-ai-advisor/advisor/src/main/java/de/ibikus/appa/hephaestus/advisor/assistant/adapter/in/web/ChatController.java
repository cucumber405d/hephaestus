package de.ibikus.appa.hephaestus.advisor.assistant.adapter.in.web;

import de.ibikus.appa.hephaestus.advisor.assistant.application.service.AskService;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Answer;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.InvalidRequestException;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.ItemFact;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Proposal;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ChatController {

    static final int MAX_MESSAGE = 2_000;

    record Question(@Nullable UUID conversationId, @Nullable String message) {}

    record Source(String id, String title) {}

    record Offer(UUID id, String itemId, String name, int quantity, BigDecimal price, Instant expiresAt) {

        static @Nullable Offer of(@Nullable Proposal proposal) {
            return proposal == null
                    ? null
                    : new Offer(
                            proposal.id(),
                            proposal.itemId(),
                            proposal.name(),
                            proposal.quantity(),
                            proposal.price(),
                            proposal.expiresAt());
        }
    }

    record Usage(int tokens) {}

    record Reply(
            UUID answerId,
            String answer,
            List<Source> sources,
            List<ItemFact> items,
            @Nullable Offer proposal,
            boolean refused,
            Usage usage) {

        static Reply of(Answer answer) {
            return new Reply(
                    answer.id(),
                    answer.text(),
                    answer.sources().stream()
                            .map(section -> new Source(section.id(), section.title()))
                            .toList(),
                    answer.items(),
                    Offer.of(answer.proposal()),
                    answer.refused(),
                    new Usage(answer.tokens()));
        }
    }

    private final AskService service;

    ChatController(AskService service) {
        this.service = service;
    }

    @PostMapping("/api/chat")
    Reply ask(@RequestBody Question question) {
        var message = question.message();
        if (question.conversationId() == null || message == null || message.isBlank()) {
            throw new InvalidRequestException("conversationId and message are required");
        }
        if (message.length() > MAX_MESSAGE) {
            throw new InvalidRequestException("message must not be longer than " + MAX_MESSAGE + " characters");
        }
        return Reply.of(service.ask(question.conversationId(), message.strip()));
    }
}
