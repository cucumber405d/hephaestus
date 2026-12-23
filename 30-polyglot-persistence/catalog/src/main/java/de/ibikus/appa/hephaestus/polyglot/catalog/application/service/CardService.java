package de.ibikus.appa.hephaestus.polyglot.catalog.application.service;

import de.ibikus.appa.hephaestus.polyglot.catalog.application.port.out.CardStore;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.AttributeFilter;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Attributes;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Category;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.InvalidValueException;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Item;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.ItemId;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.ItemNotFoundException;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Money;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.PriceChange;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.stereotype.Service;

/** Use cases of the item cards. Transactions belong to the store: each of its methods is one. */
@Service
public class CardService {

    public static final int MAX_LIMIT = 100;

    private final CardStore store;
    private final Clock clock;

    public CardService(CardStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    public Timed<Item> create(Item item) {
        var at = now();
        return Timed.of(() -> {
            store.create(item, at);
            return item;
        });
    }

    public Timed<Item> get(ItemId id) {
        return Timed.of(() -> store.find(id).orElseThrow(() -> notFound(id)));
    }

    public Timed<Item> changePrice(ItemId id, long expectedVersion, Money price) {
        var at = now();
        return Timed.of(() -> store.changePrice(id, expectedVersion, price, at));
    }

    /** The category decides which attributes are allowed, so the item is read first; the time is the change alone. */
    public Timed<Item> setAttribute(ItemId id, long expectedVersion, String name, Object value) {
        var normalized = Attributes.normalize(name, value);
        store.find(id).orElseThrow(() -> notFound(id)).withAttribute(name, normalized);
        return Timed.of(() -> store.setAttribute(id, expectedVersion, name, normalized));
    }

    public Timed<ItemId> delete(ItemId id) {
        return Timed.of(() -> {
            store.delete(id);
            return id;
        });
    }

    public Timed<List<PriceChange>> priceHistory(ItemId id) {
        var history = Timed.of(() -> store.priceHistory(id));
        // Every item has at least the price it was created with
        if (history.value().isEmpty()) {
            throw notFound(id);
        }
        return history;
    }

    public Timed<List<Item>> findByAttribute(Category category, AttributeFilter filter, int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new InvalidValueException("limit must be between 1 and " + MAX_LIMIT);
        }
        return Timed.of(() -> store.findByAttribute(category, filter, limit));
    }

    public Timed<String> checksum() {
        return Timed.of(store::checksum);
    }

    /** Milliseconds: the finest time both stores keep (MongoDB dates have no more). */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MILLIS);
    }

    private static ItemNotFoundException notFound(ItemId id) {
        return new ItemNotFoundException("No item " + id.value());
    }
}
