package de.ibikus.appa.hephaestus.polyglot.catalog.application.port.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.ibikus.appa.hephaestus.polyglot.catalog.domain.AttributeFilter;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Attributes;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Category;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Item;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.ItemId;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.ItemNotFoundException;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Money;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.PriceChange;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.VersionConflictException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What a card store must do, whatever database is behind it. Every adapter's integration test extends this. */
public abstract class CardStoreContract {

    private static final Instant CREATED = Instant.parse("2026-12-24T09:00:00.123Z");
    private static final Instant LATER = CREATED.plusSeconds(60);
    private static final Money PRICE = Money.of("120.50", "EUR");
    private static final Money NEW_PRICE = Money.of("99.00", "EUR");

    protected abstract CardStore store();

    protected abstract void deleteEverything();

    /** Makes every write to the price history fail until the returned handle is closed. */
    protected abstract AutoCloseable breakPriceHistory();

    @BeforeEach
    void startEmpty() {
        deleteEverything();
    }

    @Test
    void createsAndFinds() {
        var sword = sword("92.5");

        store().create(sword, CREATED);

        assertThat(store().find(sword.id())).contains(sword);
        assertThat(store().priceHistory(sword.id())).containsExactly(new PriceChange(PRICE, CREATED));
        assertThat(store().find(ItemId.newId())).isEmpty();
    }

    @Test
    void keepsNumbersExact() {
        var sword = sword("92.5");
        var armor = item(Category.ARMOR, Map.of("plates", 12, "weightKg", new BigDecimal("0.1")));
        store().create(sword, CREATED);
        store().create(armor, CREATED);

        assertThat(attributes(sword)).containsEntry("bladeLengthCm", new BigDecimal("92.5"));
        // BigDecimal.equals compares the scale too: 12 must not come back as 12.0
        assertThat(attributes(armor))
                .containsEntry("plates", new BigDecimal("12"))
                .containsEntry("weightKg", new BigDecimal("0.1"));
    }

    @Test
    void changesPriceAndKeepsTheHistory() {
        var sword = sword("90");
        store().create(sword, CREATED);

        var changed = store().changePrice(sword.id(), 1, NEW_PRICE, LATER);

        assertThat(changed).isEqualTo(sword.withPrice(NEW_PRICE));
        assertThat(store().find(sword.id())).contains(changed);
        assertThat(store().priceHistory(sword.id()))
                .containsExactly(new PriceChange(PRICE, CREATED), new PriceChange(NEW_PRICE, LATER));
    }

    @Test
    void historyFollowsTheChangesNotTheClock() {
        var sword = sword("90");
        store().create(sword, CREATED);
        var beforeCreation = CREATED.minusSeconds(1);

        store().changePrice(sword.id(), 1, NEW_PRICE, beforeCreation);

        assertThat(store().priceHistory(sword.id()))
                .containsExactly(new PriceChange(PRICE, CREATED), new PriceChange(NEW_PRICE, beforeCreation));
    }

    @Test
    void setsOneAttributeAndLeavesTheOthers() {
        var sword = sword("90");
        store().create(sword, CREATED);

        var changed = store().setAttribute(sword.id(), 1, "weightKg", new BigDecimal("1.4"));

        assertThat(changed).isEqualTo(sword.withAttribute("weightKg", new BigDecimal("1.4")));
        assertThat(store().find(sword.id())).contains(changed);
    }

    @Test
    void rejectsStaleVersion() {
        var sword = sword("90");
        store().create(sword, CREATED);
        var changed = store().changePrice(sword.id(), 1, NEW_PRICE, LATER);

        assertThatThrownBy(() -> store().changePrice(sword.id(), 1, PRICE, LATER))
                .isInstanceOf(VersionConflictException.class);
        assertThatThrownBy(() -> store().setAttribute(sword.id(), 1, "steel", "C45"))
                .isInstanceOf(VersionConflictException.class);

        assertThat(store().find(sword.id())).contains(changed);
        assertThat(store().priceHistory(sword.id())).hasSize(2);
    }

    @Test
    void unknownItemCannotBeChanged() {
        assertThatThrownBy(() -> store().changePrice(ItemId.newId(), 1, NEW_PRICE, LATER))
                .isInstanceOf(ItemNotFoundException.class);
        assertThatThrownBy(() -> store().setAttribute(ItemId.newId(), 1, "steel", "C45"))
                .isInstanceOf(ItemNotFoundException.class);
    }

    @Test
    void ofTwoSimultaneousChangesExactlyOneWins() throws Exception {
        var sword = sword("90");
        store().create(sword, CREATED);
        var start = new CyclicBarrier(2);
        Callable<Boolean> change = () -> {
            start.await();
            try {
                store().changePrice(sword.id(), 1, NEW_PRICE, LATER);
                return true;
            } catch (VersionConflictException e) {
                return false;
            }
        };

        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(change);
            var second = pool.submit(change);

            assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(true, false);
        }
        assertThat(store().find(sword.id()).orElseThrow().version()).isEqualTo(2);
        assertThat(store().priceHistory(sword.id())).hasSize(2);
    }

    @Test
    void priceChangeWritesHistoryAtomically() throws Exception {
        var sword = sword("90");
        store().create(sword, CREATED);

        try (var broken = breakPriceHistory()) {
            assertThatThrownBy(() -> store().changePrice(sword.id(), 1, NEW_PRICE, LATER))
                    .isNotInstanceOf(UnsupportedOperationException.class);
        }

        assertThat(store().find(sword.id())).contains(sword);
        assertThat(store().priceHistory(sword.id())).hasSize(1);
    }

    @Test
    void deletesTheItemWithItsHistory() {
        var sword = sword("90");
        store().create(sword, CREATED);

        store().delete(sword.id());
        store().delete(sword.id());

        assertThat(store().find(sword.id())).isEmpty();
        assertThat(store().priceHistory(sword.id())).isEmpty();
    }

    @Test
    void filtersByEqualAndRange() {
        var shortSword = sword("60");
        var longSword = sword("92.5");
        var greatSword = sword("120");
        var armor = item(Category.ARMOR, Map.of("plates", 12, "steel", "C60"));
        List.of(greatSword, armor, longSword, shortSword).forEach(item -> store().create(item, CREATED));

        assertThat(blades("60", "92.5")).containsExactlyElementsOf(sortedById(shortSword, longSword));
        assertThat(blades("92.6", null)).containsExactly(greatSword);
        assertThat(blades(null, "59.9")).isEmpty();
        assertThat(store().findByAttribute(Category.ARMOR, new AttributeFilter.Equal("steel", "C60"), 10))
                .containsExactly(armor);
        assertThat(store().findByAttribute(
                                Category.WEAPONS,
                                new AttributeFilter.Equal("bladeLengthCm", new BigDecimal("92.5")),
                                10))
                .containsExactly(longSword);
        assertThat(store().findByAttribute(Category.WEAPONS, new AttributeFilter.Equal("steel", "C60"), 2))
                .hasSize(2);
    }

    @Test
    void checksumChangesWithVersion() {
        assertThat(store().checksum()).startsWith("0:");
        var sword = sword("90");
        store().create(sword, CREATED);
        var created = store().checksum();
        assertThat(created).matches("1:[0-9a-f]{12}").isEqualTo(store().checksum());

        store().changePrice(sword.id(), 1, NEW_PRICE, LATER);

        assertThat(store().checksum()).startsWith("1:").isNotEqualTo(created);
    }

    /** Items created within one millisecond have random order: the time part of their ids (UUID version 7) is equal. */
    private static List<Item> sortedById(Item... items) {
        return Stream.of(items)
                .sorted(Comparator.comparing(item -> item.id().value().toString()))
                .toList();
    }

    private List<Item> blades(String from, String to) {
        var range = new AttributeFilter.Range(
                "bladeLengthCm", from == null ? null : new BigDecimal(from), to == null ? null : new BigDecimal(to));
        return store().findByAttribute(Category.WEAPONS, range, 10);
    }

    private Map<String, Object> attributes(Item item) {
        return store().find(item.id()).orElseThrow().attributes().values();
    }

    private static Item sword(String bladeLength) {
        return item(Category.WEAPONS, Map.of("bladeLengthCm", new BigDecimal(bladeLength), "steel", "C60"));
    }

    private static Item item(Category category, Map<String, Object> attributes) {
        return Item.create("Schmiedestück", "Handgeschmiedet", category, PRICE, new Attributes(attributes));
    }
}
