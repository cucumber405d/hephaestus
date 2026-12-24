package de.ibikus.appa.hephaestus.advisor.workshop.application.port.out;

import de.ibikus.appa.hephaestus.advisor.workshop.domain.BasketChange;
import de.ibikus.appa.hephaestus.advisor.workshop.domain.BasketLine;
import de.ibikus.appa.hephaestus.advisor.workshop.domain.Item;
import de.ibikus.appa.hephaestus.advisor.workshop.domain.ItemQuery;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Items, stock and baskets of the workshop. */
public interface Workshop {

    /** Items with any of the words, those with more of them first; without a text by name. */
    List<Item> find(ItemQuery query);

    Optional<Item> item(String id);

    /**
     * Puts the items into the basket once, however often the same change arrives. The stock is checked, not reserved.
     *
     * @throws de.ibikus.appa.hephaestus.advisor.workshop.domain.ItemNotFoundException there is no such item
     * @throws de.ibikus.appa.hephaestus.advisor.workshop.domain.OfferChangedException another price, or not enough pieces
     */
    void put(BasketChange change);

    List<BasketLine> basket(UUID basketId);
}
