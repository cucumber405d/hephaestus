package de.ibikus.appa.hephaestus.polyglot.catalog.adapter.out.jsonb;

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
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.json.JsonMapper;

/** Cards in PostgreSQL: columns for what every item has, jsonb for the attributes. */
@Repository
@ConditionalOnProperty(name = "catalog.store", havingValue = "postgres")
class JsonbCardStore implements CardStore {

    private static final String COLUMNS =
            "id, name, description, category, price_amount, price_currency, attributes, version";

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final ObjectReader attributesReader;

    JsonbCardStore(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
        this.attributesReader =
                json.readerForMapOf(Object.class).with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    }

    @Override
    @Transactional
    public void create(Item item, Instant at) {
        jdbc.sql("""
                        insert into item
                            (id, name, description, category, price_amount, price_currency, attributes, version)
                        values (:id, :name, :description, :category, :amount, :currency,
                                cast(:attributes as jsonb), :version)""")
                .param("id", item.id().value())
                .param("name", item.name())
                .param("description", item.description())
                .param("category", item.category().name())
                .param("amount", item.price().amount())
                .param("currency", item.price().currency())
                .param("attributes", json.writeValueAsString(item.attributes().values()))
                .param("version", item.version())
                .update();
        addToHistory(item, at);
    }

    @Override
    public Optional<Item> find(ItemId id) {
        return jdbc.sql("select " + COLUMNS + " from item where id = :id")
                .param("id", id.value())
                .query(this::item)
                .optional();
    }

    @Override
    @Transactional
    public Item changePrice(ItemId id, long expectedVersion, Money price, Instant at) {
        // Of two concurrent updates the second waits for the row lock, sees the raised version and finds no row
        var changed = jdbc.sql("""
                        update item
                        set price_amount = :amount, price_currency = :currency, version = version + 1
                        where id = :id and version = :version
                        returning\s""" + COLUMNS)
                .param("amount", price.amount())
                .param("currency", price.currency())
                .param("id", id.value())
                .param("version", expectedVersion)
                .query(this::item)
                .optional()
                .orElseThrow(() -> notChanged(id, expectedVersion));
        addToHistory(changed, at);
        return changed;
    }

    @Override
    @Transactional
    public Item setAttribute(ItemId id, long expectedVersion, String name, Object value) {
        // || merges on the server: the client does not send the other attributes, PostgreSQL still writes a whole row
        return jdbc.sql("""
                        update item
                        set attributes = attributes || cast(:change as jsonb), version = version + 1
                        where id = :id and version = :version
                        returning\s""" + COLUMNS)
                .param("change", json.writeValueAsString(Map.of(name, value)))
                .param("id", id.value())
                .param("version", expectedVersion)
                .query(this::item)
                .optional()
                .orElseThrow(() -> notChanged(id, expectedVersion));
    }

    @Override
    @Transactional
    public void delete(ItemId id) {
        // price_history goes with it: on delete cascade
        jdbc.sql("delete from item where id = :id").param("id", id.value()).update();
    }

    @Override
    public List<PriceChange> priceHistory(ItemId id) {
        return jdbc.sql("select amount, currency, at from price_history where item_id = :id order by version")
                .param("id", id.value())
                .query((rs, row) -> new PriceChange(
                        new Money(rs.getBigDecimal("amount"), rs.getString("currency")),
                        rs.getObject("at", OffsetDateTime.class).toInstant()))
                .list();
    }

    @Override
    public List<Item> findByAttribute(Category category, AttributeFilter filter, int limit) {
        var statement = switch (filter) {
            case AttributeFilter.Equal(var name, var value) ->
                select("attributes @> cast(:part as jsonb)")
                        .param("part", json.writeValueAsString(Map.of(name, value)));
            case AttributeFilter.Range(var name, var from, var to) -> {
                // The expression must be the one of the index (V1); the filter lets only known names through
                var number = "(attributes -> '" + name + "')::numeric";
                if (from == null) {
                    yield select(number + " <= :to").param("to", to);
                }
                if (to == null) {
                    yield select(number + " >= :from").param("from", from);
                }
                yield select(number + " between :from and :to")
                        .param("from", from)
                        .param("to", to);
            }
        };
        return statement
                .param("category", category.name())
                .param("limit", limit)
                .query(this::item)
                .list();
    }

    @Override
    public String checksum() {
        var checksum = new CardChecksum();
        jdbc.sql("select id, version from item order by id")
                .query((RowCallbackHandler) rs -> checksum.add(rs.getObject("id", UUID.class), rs.getLong("version")));
        return checksum.value();
    }

    private JdbcClient.StatementSpec select(String condition) {
        return jdbc.sql("select " + COLUMNS + " from item where category = :category and " + condition
                + " order by id limit :limit");
    }

    private void addToHistory(Item item, Instant at) {
        jdbc.sql("""
                        insert into price_history (item_id, version, amount, currency, at)
                        values (:id, :version, :amount, :currency, :at)""")
                .param("id", item.id().value())
                .param("version", item.version())
                .param("amount", item.price().amount())
                .param("currency", item.price().currency())
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
    }

    private RuntimeException notChanged(ItemId id, long expectedVersion) {
        return find(id).<RuntimeException>map(item -> new VersionConflictException(
                        "Item " + id.value() + " has version " + item.version() + ", not " + expectedVersion))
                .orElseGet(() -> new ItemNotFoundException("No item " + id.value()));
    }

    private Item item(ResultSet rs, int row) throws SQLException {
        Map<String, Object> attributes = attributesReader.readValue(rs.getString("attributes"));
        return new Item(
                new ItemId(rs.getObject("id", UUID.class)),
                rs.getString("name"),
                rs.getString("description"),
                Category.valueOf(rs.getString("category")),
                new Money(rs.getBigDecimal("price_amount"), rs.getString("price_currency")),
                new Attributes(attributes),
                rs.getLong("version"));
    }
}
