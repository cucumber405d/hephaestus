package de.ibikus.appa.hephaestus.polyglot.search.adapter.in.kafka;

import de.ibikus.appa.hephaestus.polyglot.search.application.port.out.ItemIndex;
import java.util.List;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Carries the catalog's changes into the index, a batch at a time. */
@Component
class ItemChangeListener {

    static final String ID = "items";

    private final ItemIndex index;
    private final ItemChangeReader reader;

    ItemChangeListener(ItemIndex index, ItemChangeReader reader) {
        this.index = index;
        this.reader = reader;
    }

    /** Started by {@link Projection}, once there is an index to write to. */
    @KafkaListener(
            id = ID,
            idIsGroup = false,
            groupId = "search",
            topics = "${search.topic}",
            batch = "true",
            autoStartup = "false")
    void apply(List<ConsumerRecord<String, String>> records) {
        index.apply(ItemIndex.ALIAS, records.stream().map(reader::read).toList());
    }
}
