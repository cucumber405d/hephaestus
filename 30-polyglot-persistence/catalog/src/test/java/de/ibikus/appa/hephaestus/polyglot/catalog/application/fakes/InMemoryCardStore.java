package de.ibikus.appa.hephaestus.polyglot.catalog.application.fakes;

import de.ibikus.appa.hephaestus.polyglot.catalog.application.port.out.CardStore;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.AttributeFilter;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.CardChecksum;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Category;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Item;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.ItemId;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.ItemNotFoundException;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Money;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.PriceChange;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.VersionConflictException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** A card store without a database for the web tests; it keeps the same contract (InMemoryCardStoreTest). */
public class InMemoryCardStore implements CardStore {

    private static final Comparator<Item> BY_ID =
            Comparator.comparing(item -> item.id().value().toString());

    private final Map<ItemId, Item> items = new HashMap<>();
    private final Map<ItemId, List<PriceChange>> history = new HashMap<>();
    private boolean historyBroken;

    public synchronized void clear() {
        items.clear();
        history.clear();
    }

    public synchronized void breakHistory(boolean broken) {
        historyBroken = broken;
    }

    @Override
    public synchronized void create(Item item, Instant at) {
        history.put(item.id(), new ArrayList<>(List.of(new PriceChange(item.price(), at))));
        items.put(item.id(), item);
    }

    @Override
    public synchronized Optional<Item> find(ItemId id) {
        return Optional.ofNullable(items.get(id));
    }

    @Override
    public synchronized Item changePrice(ItemId id, long expectedVersion, Money price, Instant at) {
        var changed = current(id, expectedVersion).withPrice(price);
        if (historyBroken) {
            throw new IllegalStateException("history is broken");
        }
        history.get(id).add(new PriceChange(price, at));
        items.put(id, changed);
        return changed;
    }

    @Override
    public synchronized Item setAttribute(ItemId id, long expectedVersion, String name, Object value) {
        var changed = current(id, expectedVersion).withAttribute(name, value);
        items.put(id, changed);
        return changed;
    }

    @Override
    public synchronized void delete(ItemId id) {
        items.remove(id);
        history.remove(id);
    }

    @Override
    public synchronized List<PriceChange> priceHistory(ItemId id) {
        return List.copyOf(history.getOrDefault(id, List.of()));
    }

    @Override
    public synchronized List<Item> findByAttribute(Category category, AttributeFilter filter, int limit) {
        return items.values().stream()
                .filter(item -> item.category() == category
                        && matches(item.attributes().values().get(filter.name()), filter))
                .sorted(BY_ID)
                .limit(limit)
                .toList();
    }

    @Override
    public synchronized String checksum() {
        var checksum = new CardChecksum();
        items.values().stream()
                .sorted(BY_ID)
                .forEach(item -> checksum.add(item.id().value(), item.version()));
        return checksum.value();
    }

    private Item current(ItemId id, long expectedVersion) {
        var item = find(id).orElseThrow(() -> new ItemNotFoundException("No item " + id.value()));
        if (item.version() != expectedVersion) {
            throw new VersionConflictException("Another version");
        }
        return item;
    }

    private static boolean matches(Object value, AttributeFilter filter) {
        return switch (filter) {
            case AttributeFilter.Equal equal -> equal.value().equals(value);
            case AttributeFilter.Range range ->
                value instanceof BigDecimal number
                        && (range.from() == null || number.compareTo(range.from()) >= 0)
                        && (range.to() == null || number.compareTo(range.to()) <= 0);
        };
    }
}
