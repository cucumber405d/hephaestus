package de.ibikus.appa.hephaestus.advisor.assistant.application.service;

import de.ibikus.appa.hephaestus.advisor.assistant.application.port.out.Baskets;
import de.ibikus.appa.hephaestus.advisor.assistant.application.port.out.Proposals;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.BasketLine;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.ItemFact;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.OfferChangedException;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Proposal;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Proposal.State;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.ProposalExpiredException;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.ProposalNotFoundException;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Wish;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Between the wish the model has understood and the basket stands a person who confirms. */
@Service
public class ProposalService {

    static final Duration LIFETIME = Duration.ofMinutes(10);

    private final Proposals proposals;
    private final Baskets baskets;
    private final Clock clock;

    ProposalService(Proposals proposals, Baskets baskets, Clock clock) {
        this.proposals = proposals;
        this.baskets = baskets;
        this.clock = clock;
    }

    Proposal propose(UUID conversationId, Wish wish, ItemFact item) {
        var proposal = new Proposal(
                UUID.randomUUID(),
                conversationId,
                item.id(),
                item.name(),
                wish.quantity(),
                item.price(),
                clock.instant().plus(LIFETIME),
                State.OPEN);
        proposals.save(proposal);
        return proposal;
    }

    /**
     * Not one transaction: SENT has to be on record before the call. If the answer of the workshop gets lost, the next
     * confirmation sends the same change again, and the workshop recognises it by its id.
     */
    // tag::confirm[]
    public List<BasketLine> confirm(UUID id) {
        var proposal = proposals.find(id).orElseThrow(() -> new ProposalNotFoundException(id));
        if (proposal.state() == State.CONFIRMED) {
            return baskets.basket(proposal.conversationId());
        }
        if (proposal.expired(clock.instant())) {
            throw new ProposalExpiredException(id);
        }
        proposals.save(proposal.in(State.SENT));
        try {
            var basket = baskets.put(proposal);
            proposals.save(proposal.in(State.CONFIRMED));
            return basket;
        } catch (OfferChangedException e) {
            proposals.save(proposal.in(State.OPEN));
            throw e;
        }
    }
    // end::confirm[]
}
