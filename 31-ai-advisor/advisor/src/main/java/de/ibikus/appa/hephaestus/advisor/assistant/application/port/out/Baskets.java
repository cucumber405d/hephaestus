package de.ibikus.appa.hephaestus.advisor.assistant.application.port.out;

import de.ibikus.appa.hephaestus.advisor.assistant.domain.BasketLine;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Proposal;
import java.util.List;
import java.util.UUID;

/** The baskets of the workshop. Only a confirmation reaches them, never the model. */
public interface Baskets {

    /**
     * Puts the proposal into the basket, once however often it is called.
     *
     * @throws de.ibikus.appa.hephaestus.advisor.assistant.domain.OfferChangedException another price, or not enough pieces
     * @throws de.ibikus.appa.hephaestus.advisor.assistant.domain.WorkshopUnavailableException nobody knows whether it has arrived
     */
    List<BasketLine> put(Proposal proposal);

    List<BasketLine> basket(UUID id);
}
