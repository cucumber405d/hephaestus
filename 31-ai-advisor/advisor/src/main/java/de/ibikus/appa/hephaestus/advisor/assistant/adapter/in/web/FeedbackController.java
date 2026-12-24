package de.ibikus.appa.hephaestus.advisor.assistant.adapter.in.web;

import de.ibikus.appa.hephaestus.advisor.assistant.application.service.ConversationService;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.InvalidRequestException;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Was the answer of any use? Kept with question, sources and model: tomorrow's evaluation questions come from here. */
@RestController
class FeedbackController {

    private static final int MAX_COMMENT = 1_000;

    record Feedback(@Nullable Boolean helpful, @Nullable String comment) {}

    private final ConversationService conversations;

    FeedbackController(ConversationService conversations) {
        this.conversations = conversations;
    }

    @PostMapping("/api/answers/{id}/feedback")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void rate(@PathVariable UUID id, @RequestBody Feedback feedback) {
        var comment = feedback.comment();
        if (feedback.helpful() == null || (comment != null && comment.length() > MAX_COMMENT)) {
            throw new InvalidRequestException(
                    "helpful is required, comment has at most " + MAX_COMMENT + " characters");
        }
        conversations.rate(id, feedback.helpful(), comment);
    }
}
