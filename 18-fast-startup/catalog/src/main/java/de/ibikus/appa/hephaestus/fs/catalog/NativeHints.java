package de.ibikus.appa.hephaestus.fs.catalog;

import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;

/**
 * Hints for the GraalVM native image (closed world: only what the build saw is in the binary). Spring, Hibernate and
 * the libraries register most of their own; these are the application's own resources read by name at run time.
 */
class NativeHints implements RuntimeHintsRegistrar {

    @Override
    public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
        // the hand-written contract, served as a static file to Swagger UI
        hints.resources().registerPattern("static/catalog-api.yaml");
        // Flyway lists and reads its migrations by name
        hints.resources().registerPattern("db/migration/*.sql");
    }
}
