package de.ibikus.appa.hephaestus.fs.catalog;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Application-wide beans. A Clock bean keeps time-dependent code testable. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ImportRuntimeHints(NativeHints.class)
class CatalogConfiguration {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
