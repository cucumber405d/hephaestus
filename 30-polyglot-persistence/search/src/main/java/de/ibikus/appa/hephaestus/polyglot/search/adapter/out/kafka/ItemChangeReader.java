package de.ibikus.appa.hephaestus.polyglot.search.adapter.out.kafka;

import com.fasterxml.jackson.annotation.JsonProperty;
import de.ibikus.appa.hephaestus.polyglot.search.domain.ItemChange;
import de.ibikus.appa.hephaestus.polyglot.search.domain.ItemDocument;
import java.math.BigDecimal;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the topic catalog.public.item: key = item id, value = the table's row, no value = the row was deleted. The row
 * is the catalog's private schema; a renamed column breaks this class, which is the price of reading tables (ADR-0043).
 */
@Component
class ItemChangeReader {

    /** The columns the connector sends; new ones are ignored. */
    private record Row(
            @Nullable String name,
            @Nullable String description,
            @Nullable String category,
            @JsonProperty("price_amount") @Nullable BigDecimal priceAmount,
            @JsonProperty("price_currency") @Nullable String priceCurrency,
            @Nullable Long version) {}

    private final JsonMapper json;

    ItemChangeReader(JsonMapper json) {
        this.json = json;
    }

    ItemChange read(ConsumerRecord<String, String> record) {
        var id = UUID.fromString(record.key());
        if (record.value() == null) {
            return new ItemChange.Delete(id);
        }
        var row = json.readValue(record.value(), Row.class);
        if (row == null) {
            throw new IllegalArgumentException("Item " + id + " has the text null as its value, not a tombstone:"
                    + " the connector needs delete.tombstone.handling.mode=delete-to-tombstone");
        }
        if (row.name() == null
                || row.category() == null
                || row.priceAmount() == null
                || row.priceCurrency() == null
                || row.version() == null) {
            throw new IllegalArgumentException(
                    "Row of item " + id + " lacks a column: has the catalog's table changed?");
        }
        return new ItemChange.Upsert(new ItemDocument(
                id,
                row.name(),
                row.description(),
                row.category(),
                row.priceAmount(),
                row.priceCurrency(),
                row.version()));
    }
}
