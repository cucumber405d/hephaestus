package de.ibikus.appa.hephaestus.polyglot.catalog.adapter.out.mongo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mongodb.MongoWriteException;
import com.mongodb.client.MongoDatabase;
import de.ibikus.appa.hephaestus.polyglot.catalog.MongoTestcontainers;
import de.ibikus.appa.hephaestus.polyglot.catalog.application.port.out.CardStore;
import de.ibikus.appa.hephaestus.polyglot.catalog.application.port.out.CardStoreContract;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.bson.Document;
import org.bson.types.Decimal128;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = "CATALOG_STORE=mongo")
@Import(MongoTestcontainers.class)
class MongoCardStoreIT extends CardStoreContract {

    @Autowired
    CardStore store;

    @Autowired
    MongoDatabase database;

    @Autowired
    ObjectProvider<DataSource> dataSource;

    @Override
    protected CardStore store() {
        return store;
    }

    @Override
    protected void deleteEverything() {
        database.getCollection("item").deleteMany(new Document());
        database.getCollection("price_history").deleteMany(new Document());
    }

    @Override
    protected AutoCloseable breakPriceHistory() {
        validateHistory(new Document("impossible", new Document("$exists", true)));
        return () -> validateHistory(new Document());
    }

    @Test
    void databaseRejectsWrongShape() {
        var withoutPlates = armor(new Document("steel", "C60"));
        var platesAsText = armor(new Document("plates", "twelve"));

        // Right in everything but the price, otherwise the refusal would prove nothing about it
        var negativePrice = armor(new Document("plates", new Decimal128(new BigDecimal(12))));
        negativePrice.get("price", Document.class).put("amount", new Decimal128(new BigDecimal("-1")));

        for (var wrong : List.of(withoutPlates, platesAsText, negativePrice)) {
            assertThatThrownBy(() -> database.getCollection("item").insertOne(wrong))
                    .isInstanceOf(MongoWriteException.class)
                    .hasMessageContaining("failed validation");
        }
        database.getCollection("item").insertOne(armor(new Document("plates", new Decimal128(new BigDecimal(12)))));
    }

    @Test
    void schemaCanBeAppliedAgain() {
        MongoSchemaSetup.apply(database);

        assertThat(database.getCollection("item").listIndexes().into(new ArrayList<>()))
                .hasSize(2);
    }

    @Test
    void doesNotNeedPostgres() {
        assertThat(dataSource.getIfAvailable()).isNull();
    }

    private void validateHistory(Document validator) {
        database.runCommand(new Document("collMod", "price_history").append("validator", validator));
    }

    private static Document armor(Document attributes) {
        return new Document("_id", UUID.randomUUID())
                .append("name", "Harnisch")
                .append("category", "ARMOR")
                .append("price", new Document("amount", new Decimal128(10)).append("currency", "EUR"))
                .append("attributes", attributes)
                .append("version", 1L);
    }
}
