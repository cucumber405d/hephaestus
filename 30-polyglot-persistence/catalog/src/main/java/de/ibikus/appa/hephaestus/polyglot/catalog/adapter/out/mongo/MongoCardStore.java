package de.ibikus.appa.hephaestus.polyglot.catalog.adapter.out.mongo;

import com.mongodb.client.ClientSession;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.FindOneAndUpdateOptions;
import com.mongodb.client.model.Projections;
import com.mongodb.client.model.ReturnDocument;
import com.mongodb.client.model.Sorts;
import com.mongodb.client.model.Updates;
import de.ibikus.appa.hephaestus.polyglot.catalog.application.port.out.CardStore;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.AttributeFilter;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Attributes;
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
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.Decimal128;

/** Cards in MongoDB: one document per item, the price history in a collection of its own. */
class MongoCardStore implements CardStore {

    private static final FindOneAndUpdateOptions RETURN_CHANGED =
            new FindOneAndUpdateOptions().returnDocument(ReturnDocument.AFTER);

    private final MongoClient client;
    private final MongoCollection<Document> items;
    private final MongoCollection<Document> history;

    MongoCardStore(MongoClient client, MongoDatabase database) {
        this.client = client;
        this.items = database.getCollection(MongoSchemaSetup.ITEMS);
        this.history = database.getCollection(MongoSchemaSetup.PRICE_HISTORY);
    }

    @Override
    public void create(Item item, Instant at) {
        inTransaction(session -> {
            items.insertOne(session, document(item));
            return addToHistory(session, item, at);
        });
    }

    @Override
    public Optional<Item> find(ItemId id) {
        return Optional.ofNullable(items.find(Filters.eq("_id", id.value())).first())
                .map(MongoCardStore::item);
    }

    @Override
    public Item changePrice(ItemId id, long expectedVersion, Money price, Instant at) {
        return inTransaction(session -> {
            var changed = items.findOneAndUpdate(
                    session, version(id, expectedVersion), change("price", document(price)), RETURN_CHANGED);
            if (changed == null) {
                throw notChanged(id, expectedVersion);
            }
            return addToHistory(session, item(changed), at);
        });
    }

    /** One document, so atomic without a transaction. */
    @Override
    public Item setAttribute(ItemId id, long expectedVersion, String name, Object value) {
        var changed = items.findOneAndUpdate(
                version(id, expectedVersion), change("attributes." + name, bson(value)), RETURN_CHANGED);
        if (changed == null) {
            throw notChanged(id, expectedVersion);
        }
        return item(changed);
    }

    /** No foreign keys, no cascade: the history is deleted here. */
    @Override
    public void delete(ItemId id) {
        inTransaction(session -> {
            history.deleteMany(session, Filters.eq("item", id.value()));
            return items.deleteOne(session, Filters.eq("_id", id.value()));
        });
    }

    @Override
    public List<PriceChange> priceHistory(ItemId id) {
        return history.find(Filters.eq("item", id.value()))
                .sort(Sorts.ascending("version"))
                .map(entry -> new PriceChange(
                        money(entry.get("price", Document.class)),
                        entry.getDate("at").toInstant()))
                .into(new ArrayList<>());
    }

    @Override
    public List<Item> findByAttribute(Category category, AttributeFilter filter, int limit) {
        var field = "attributes." + filter.name();
        var conditions = new ArrayList<Bson>();
        conditions.add(Filters.eq("category", category.name()));
        switch (filter) {
            case AttributeFilter.Equal equal -> conditions.add(Filters.eq(field, bson(equal.value())));
            case AttributeFilter.Range range -> {
                if (range.from() != null) {
                    conditions.add(Filters.gte(field, bson(range.from())));
                }
                if (range.to() != null) {
                    conditions.add(Filters.lte(field, bson(range.to())));
                }
            }
        }
        return items.find(Filters.and(conditions))
                .sort(Sorts.ascending("_id"))
                .limit(limit)
                .map(MongoCardStore::item)
                .into(new ArrayList<>());
    }

    @Override
    public String checksum() {
        var checksum = new CardChecksum();
        items.find()
                .projection(Projections.include("version"))
                .sort(Sorts.ascending("_id"))
                .forEach(document -> checksum.add(document.get("_id", UUID.class), document.getLong("version")));
        return checksum.value();
    }

    /**
     * MongoDB does not queue the second writer of a document like PostgreSQL does: it fails at once with a write
     * conflict. withTransaction runs the work again, and the second try sees the raised version.
     */
    private <T> T inTransaction(Function<ClientSession, T> work) {
        try (var session = client.startSession()) {
            return session.withTransaction(() -> work.apply(session));
        }
    }

    private Item addToHistory(ClientSession session, Item item, Instant at) {
        history.insertOne(
                session,
                new Document("item", item.id().value())
                        .append("version", item.version())
                        .append("price", document(item.price()))
                        .append("at", Date.from(at)));
        return item;
    }

    private RuntimeException notChanged(ItemId id, long expectedVersion) {
        return find(id).<RuntimeException>map(item -> new VersionConflictException(
                        "Item " + id.value() + " has version " + item.version() + ", not " + expectedVersion))
                .orElseGet(() -> new ItemNotFoundException("No item " + id.value()));
    }

    private static Bson version(ItemId id, long expectedVersion) {
        return Filters.and(Filters.eq("_id", id.value()), Filters.eq("version", expectedVersion));
    }

    private static Bson change(String field, Object value) {
        return Updates.combine(Updates.set(field, value), Updates.inc("version", 1L));
    }

    private static Document document(Item item) {
        var attributes = new Document();
        item.attributes().values().forEach((name, value) -> attributes.append(name, bson(value)));
        var document = new Document("_id", item.id().value()).append("name", item.name());
        if (item.description() != null) {
            document.append("description", item.description());
        }
        return document.append("category", item.category().name())
                .append("price", document(item.price()))
                .append("attributes", attributes)
                .append("version", item.version());
    }

    private static Document document(Money money) {
        return new Document("amount", new Decimal128(money.amount())).append("currency", money.currency());
    }

    private static Item item(Document document) {
        Map<String, Object> attributes = new HashMap<>();
        document.get("attributes", Document.class)
                .forEach((name, value) ->
                        attributes.put(name, value instanceof Decimal128 number ? number.bigDecimalValue() : value));
        return new Item(
                new ItemId(document.get("_id", UUID.class)),
                document.getString("name"),
                document.getString("description"),
                Category.valueOf(document.getString("category")),
                money(document.get("price", Document.class)),
                new Attributes(attributes),
                document.getLong("version"));
    }

    private static Money money(Document price) {
        return new Money(price.get("amount", Decimal128.class).bigDecimalValue(), price.getString("currency"));
    }

    /** Decimal128, never a double: 0.1 stays 0.1. */
    private static Object bson(Object value) {
        return value instanceof BigDecimal number ? new Decimal128(number) : value;
    }
}
