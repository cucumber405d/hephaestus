package de.ibikus.appa.hephaestus.polyglot.catalog;

import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * CATALOG_STORE=postgres (default) or mongo chooses the card store. It runs before the application context: the
 * auto-configuration of the other database is excluded, so the service neither connects to it nor waits for it.
 */
public class StoreMode implements EnvironmentPostProcessor {

    /** The chosen store; the adapters are conditional on it. */
    public static final String PROPERTY = "catalog.store";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        var store = environment.getProperty("CATALOG_STORE", "postgres");
        var excluded = switch (store) {
            case "postgres" -> "org.springframework.boot.mongodb.autoconfigure.MongoAutoConfiguration";
            case "mongo" -> "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration";
            default -> throw new IllegalStateException("CATALOG_STORE must be postgres or mongo, not: " + store);
        };
        environment
                .getPropertySources()
                .addFirst(new MapPropertySource(
                        "storeMode", Map.of(PROPERTY, store, "spring.autoconfigure.exclude", excluded)));
    }
}
