package de.ibikus.appa.hephaestus.polyglot.catalog.adapter.in.web;

import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Attributes;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Category;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.InvalidValueException;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Item;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Money;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.PriceChange;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The JSON of the API. Requests may lack anything, so their fields are nullable and checked while mapping. */
final class Cards {

    private Cards() {}

    /** The amount is a string: a JSON number would invite clients to read money as a double. */
    record Price(@Nullable String amount, @Nullable String currency) {

        static Price of(Money money) {
            return new Price(money.amount().toPlainString(), money.currency());
        }

        Money toMoney() {
            return Money.of(amount, currency);
        }
    }

    record NewCard(
            @Nullable String name,
            @Nullable String description,
            @Nullable Category category,
            @Nullable Price price,
            @Nullable Map<String, Object> attributes) {

        Item toItem() {
            if (name == null || category == null || price == null || attributes == null) {
                throw new InvalidValueException("name, category, price and attributes are required");
            }
            return Item.create(name, description, category, price.toMoney(), new Attributes(attributes));
        }
    }

    record AttributeValue(@Nullable Object value) {

        Object required() {
            if (value == null) {
                throw new InvalidValueException("value is required");
            }
            return value;
        }
    }

    record Card(
            UUID id,
            String name,
            @Nullable String description,
            Category category,
            Price price,
            Map<String, Object> attributes,
            long version) {

        static Card of(Item item) {
            return new Card(
                    item.id().value(),
                    item.name(),
                    item.description(),
                    item.category(),
                    Price.of(item.price()),
                    item.attributes().values(),
                    item.version());
        }
    }

    record HistoryEntry(String amount, String currency, Instant at) {

        static HistoryEntry of(PriceChange change) {
            return new HistoryEntry(
                    change.price().amount().toPlainString(), change.price().currency(), change.at());
        }
    }

    record Checksum(String checksum) {}
}
