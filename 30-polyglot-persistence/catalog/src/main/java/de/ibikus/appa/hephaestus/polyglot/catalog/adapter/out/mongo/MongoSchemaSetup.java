package de.ibikus.appa.hephaestus.polyglot.catalog.adapter.out.mongo;

import com.mongodb.MongoCommandException;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.CreateCollectionOptions;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import com.mongodb.client.model.ValidationOptions;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.bson.Document;
import org.springframework.core.io.ClassPathResource;

/**
 * What Flyway does on the PostgreSQL side: collections, validation and indexes. MongoDB needs none of it to accept
 * data, and that is the danger. Every start applies the same state again, so several instances may start together.
 */
final class MongoSchemaSetup {

    static final String ITEMS = "item";
    static final String PRICE_HISTORY = "price_history";

    private MongoSchemaSetup() {}

    private static final int NAMESPACE_EXISTS = 48;

    static void apply(MongoDatabase database) {
        // tag::setup[]
        // Transactions could create a missing collection, but without its validation
        createOrModify(database, ITEMS, new Document("$jsonSchema", schema()));
        createOrModify(database, PRICE_HISTORY, new Document());
        // One wildcard index answers equality and range on every attribute, also on those invented tomorrow
        database.getCollection(ITEMS)
                .createIndex(Indexes.compoundIndex(Indexes.ascending("category"), Indexes.ascending("attributes.$**")));
        // end::setup[]
        database.getCollection(PRICE_HISTORY)
                .createIndex(Indexes.ascending("item", "version"), new IndexOptions().unique(true));
    }

    private static void createOrModify(MongoDatabase database, String collection, Document validator) {
        try {
            database.createCollection(
                    collection,
                    new CreateCollectionOptions().validationOptions(new ValidationOptions().validator(validator)));
        } catch (MongoCommandException e) {
            if (e.getErrorCode() != NAMESPACE_EXISTS) {
                throw e;
            }
            database.runCommand(new Document("collMod", collection).append("validator", validator));
        }
    }

    private static Document schema() {
        try {
            return Document.parse(
                    new ClassPathResource("mongo/item-schema.json").getContentAsString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
