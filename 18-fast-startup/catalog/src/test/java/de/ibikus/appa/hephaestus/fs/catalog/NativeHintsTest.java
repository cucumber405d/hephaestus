package de.ibikus.appa.hephaestus.fs.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.predicate.RuntimeHintsPredicates;

/**
 * What the native image must carry beyond what Spring and the libraries register themselves. Each hint here was
 * needed by a native run (learning-notes: "native pitfalls"); each gets a predicate.
 */
class NativeHintsTest {

    private final RuntimeHints hints = new RuntimeHints();

    NativeHintsTest() {
        new NativeHints().registerHints(hints, getClass().getClassLoader());
    }

    @Test
    void contractServedToSwaggerUiIsIncluded() {
        assertThat(RuntimeHintsPredicates.resource().forResource("static/catalog-api.yaml"))
                .accepts(hints);
    }

    /** Hibernate's multi-id loader builds a UUID[] by reflection (Array.newInstance) for the entities' UUID ids. */
    @Test
    void uuidArrayCanBeInstantiatedForHibernatesMultiIdLoader() {
        assertThat(RuntimeHintsPredicates.reflection().onType(java.util.UUID[].class))
                .accepts(hints);
    }

    @Test
    void flywayMigrationsAreIncluded() {
        assertThat(RuntimeHintsPredicates.resource().forResource("db/migration/V1__category.sql"))
                .accepts(hints);
        assertThat(RuntimeHintsPredicates.resource().forResource("db/migration/V4__idempotency_key_item.sql"))
                .accepts(hints);
    }
}
