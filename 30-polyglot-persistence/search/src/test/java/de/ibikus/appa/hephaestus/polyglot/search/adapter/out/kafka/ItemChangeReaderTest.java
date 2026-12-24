package de.ibikus.appa.hephaestus.polyglot.search.adapter.out.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.ibikus.appa.hephaestus.polyglot.search.domain.ItemChange;
import de.ibikus.appa.hephaestus.polyglot.search.domain.ItemDocument;
import java.math.BigDecimal;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ItemChangeReaderTest {

    private static final UUID ID = UUID.fromString("0198a000-0000-7000-8000-000000000001");

    private final ItemChangeReader reader = new ItemChangeReader(new JsonMapper());

    @Test
    void readsARow() {
        assertThat(read("""
                {"id": "0198a000-0000-7000-8000-000000000001", "name": "Plattenrüstung", "description": null,
                 "category": "ARMOR", "price_amount": "900.00", "price_currency": "EUR", "version": 2}"""))
                .isEqualTo(new ItemChange.Upsert(
                        new ItemDocument(ID, "Plattenrüstung", null, "ARMOR", new BigDecimal("900.00"), "EUR", 2)));
    }

    @Test
    void noValueMeansDeleted() {
        assertThat(read(null)).isEqualTo(new ItemChange.Delete(ID));
    }

    @Test
    void newColumnIsIgnored() {
        assertThat(read("""
                {"name": "Hammer", "category": "TOOLS", "price_amount": "9.50", "price_currency": "EUR", "version": 1,
                 "colour": "red"}""")).isInstanceOf(ItemChange.Upsert.class);
    }

    @Test
    void missingColumnIsAnErrorThatNamesTheItem() {
        assertThatThrownBy(() -> read("""
                {"title": "Hammer", "category": "TOOLS", "price_amount": "9.50", "price_currency": "EUR",
                 "version": 1}"""))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(ID.toString());
    }

    /** On the console it looks like a tombstone, but Kafka's compaction would keep it forever. */
    @Test
    void theTextNullIsNotADeletion() {
        assertThatThrownBy(() -> read("null"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(ID.toString())
                .hasMessageContaining("null");
    }

    private ItemChange read(String value) {
        return reader.read(new ConsumerRecord<>("catalog.public.item", 0, 0, ID.toString(), value));
    }
}
