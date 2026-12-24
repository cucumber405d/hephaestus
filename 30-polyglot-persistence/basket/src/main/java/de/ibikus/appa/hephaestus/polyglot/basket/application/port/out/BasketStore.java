package de.ibikus.appa.hephaestus.polyglot.basket.application.port.out;

import de.ibikus.appa.hephaestus.polyglot.basket.domain.BasketId;
import de.ibikus.appa.hephaestus.polyglot.basket.domain.QuantityChange;
import java.util.Map;
import java.util.UUID;

/** Baskets as quantities by item id. Every access starts the basket's time to live again. */
public interface BasketStore {

    /**
     * Changes one quantity atomically and returns the whole basket; an item without pieces leaves it.
     *
     * @throws de.ibikus.appa.hephaestus.polyglot.basket.domain.InvalidQuantityException there would be more than
     *     {@link QuantityChange#MAX_QUANTITY} pieces; the basket stays as it was
     */
    Map<UUID, Integer> change(BasketId id, QuantityChange change);

    /** An unknown or expired basket is empty. */
    Map<UUID, Integer> find(BasketId id);

    void delete(BasketId id);
}
