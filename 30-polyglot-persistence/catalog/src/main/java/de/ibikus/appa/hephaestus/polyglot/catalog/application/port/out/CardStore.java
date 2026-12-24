package de.ibikus.appa.hephaestus.polyglot.catalog.application.port.out;

import de.ibikus.appa.hephaestus.polyglot.catalog.domain.AttributeFilter;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Category;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Item;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.ItemId;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Money;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.PriceChange;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Item cards with their price history. Both stores keep the same contract (CardStoreContract in the tests); every
 * changing method is one transaction.
 */
public interface CardStore {

    /** Writes the item and the first entry of its price history. */
    void create(Item item, Instant at);

    Optional<Item> find(ItemId id);

    /**
     * Writes the price and its history entry together or not at all.
     *
     * @throws de.ibikus.appa.hephaestus.polyglot.catalog.domain.VersionConflictException the item has another version
     * @throws de.ibikus.appa.hephaestus.polyglot.catalog.domain.ItemNotFoundException there is no such item
     */
    Item changePrice(ItemId id, long expectedVersion, Money price, Instant at);

    /** Changes one attribute without rewriting the others; fails like {@link #changePrice}. */
    Item setAttribute(ItemId id, long expectedVersion, String name, Object value);

    /** Deletes the item and its price history; an unknown id is not an error. */
    void delete(ItemId id);

    /** In the order of the changes, whatever the clock said. */
    List<PriceChange> priceHistory(ItemId id);

    /** Sorted by id. */
    List<Item> findByAttribute(Category category, AttributeFilter filter, int limit);

    /** {@code <count>:<hash>} over id and version of every item; the search index computes the same. */
    String checksum();
}
