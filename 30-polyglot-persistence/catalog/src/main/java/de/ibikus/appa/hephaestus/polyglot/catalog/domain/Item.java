package de.ibikus.appa.hephaestus.polyglot.catalog.domain;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

/** An item card. The version starts at 1 and grows with every change: ETag, and later the order of index updates. */
public record Item(
        ItemId id,
        String name,
        @Nullable String description,
        Category category,
        Money price,
        Attributes attributes,
        long version) {

    public Item {
        Objects.requireNonNull(id, "id");
        name = Texts.required(name, "Name", 200);
        description = Texts.optional(description, "Description", 2000);
        category.check(attributes);
    }

    public static Item create(
            String name, @Nullable String description, Category category, Money price, Attributes attributes) {
        return new Item(ItemId.newId(), name, description, category, price, attributes, 1);
    }

    public Item withPrice(Money newPrice) {
        return new Item(id, name, description, category, newPrice, attributes, version + 1);
    }

    public Item withAttribute(String attribute, Object value) {
        return new Item(id, name, description, category, price, attributes.with(attribute, value), version + 1);
    }
}
