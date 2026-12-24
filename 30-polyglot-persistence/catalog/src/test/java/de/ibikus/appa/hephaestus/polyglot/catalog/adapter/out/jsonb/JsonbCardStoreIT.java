package de.ibikus.appa.hephaestus.polyglot.catalog.adapter.out.jsonb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mongodb.client.MongoClient;
import de.ibikus.appa.hephaestus.polyglot.catalog.PostgresTestcontainers;
import de.ibikus.appa.hephaestus.polyglot.catalog.application.port.out.CardStore;
import de.ibikus.appa.hephaestus.polyglot.catalog.application.port.out.CardStoreContract;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

// No @Transactional here: the contract checks the store's own transactions
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Import(PostgresTestcontainers.class)
class JsonbCardStoreIT extends CardStoreContract {

    @Autowired
    CardStore store;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    ObjectProvider<MongoClient> mongo;

    @Override
    protected CardStore store() {
        return store;
    }

    @Override
    protected void deleteEverything() {
        jdbc.sql("delete from item").update();
    }

    @Override
    protected AutoCloseable breakPriceHistory() {
        jdbc.sql("alter table price_history add constraint broken check (false) not valid")
                .update();
        return () ->
                jdbc.sql("alter table price_history drop constraint broken").update();
    }

    @Test
    void doesNotNeedMongo() {
        assertThat(mongo.getIfAvailable()).isNull();
    }

    @Test
    void databaseRejectsWrongShape() {
        assertThatThrownBy(() -> jdbc.sql("""
                                insert into item (id, name, category, price_amount, price_currency, attributes, version)
                                values (gen_random_uuid(), 'Harnisch', 'ARMOR', 10, 'EUR', '{"steel": "C60"}', 1)""").update())
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("item_required_attribute");
    }
}
