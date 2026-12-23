package de.ibikus.appa.hephaestus.polyglot.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.mock.env.MockEnvironment;

class StoreModeTest {

    private final MockEnvironment environment = new MockEnvironment();

    @Test
    void postgresIsTheDefault() {
        apply();

        assertThat(environment.getProperty(StoreMode.PROPERTY)).isEqualTo("postgres");
        assertThat(environment.getProperty("spring.autoconfigure.exclude")).contains("Mongo");
    }

    @Test
    void mongoSwitchesTheDataSourceOff() {
        environment.setProperty("CATALOG_STORE", "mongo");
        apply();

        assertThat(environment.getProperty(StoreMode.PROPERTY)).isEqualTo("mongo");
        assertThat(environment.getProperty("spring.autoconfigure.exclude")).contains("DataSource");
    }

    @Test
    void anythingElseStopsTheStart() {
        environment.setProperty("CATALOG_STORE", "oracle");

        assertThatThrownBy(this::apply)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("postgres or mongo")
                .hasMessageContaining("oracle");
    }

    private void apply() {
        new StoreMode().postProcessEnvironment(environment, new SpringApplication(CatalogApplication.class));
    }
}
