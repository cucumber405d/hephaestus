package de.ibikus.appa.hephaestus.advisor.assistant.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Something the customer may put into the basket by confirming it. The conversation is the basket. */
public record Proposal(
        UUID id,
        UUID conversationId,
        String itemId,
        String name,
        int quantity,
        BigDecimal price,
        Instant expiresAt,
        State state) {

    public enum State {
        OPEN,
        /** On its way to the workshop, the outcome is not known yet: it may be sent again, it does not expire. */
        SENT,
        CONFIRMED
    }

    public boolean expired(Instant now) {
        return state == State.OPEN && now.isAfter(expiresAt);
    }

    public Proposal in(State next) {
        return new Proposal(id, conversationId, itemId, name, quantity, price, expiresAt, next);
    }
}
