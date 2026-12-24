package de.ibikus.appa.hephaestus.polyglot.search;

import de.ibikus.appa.hephaestus.polyglot.search.application.service.IndexGenerations;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** Once a second: start the projection if it does not run yet, and see whether a new generation has caught up. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class Projection {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    @ConditionalOnProperty(name = "search.projection.enabled", havingValue = "true", matchIfMissing = true)
    Runner projectionRunner(IndexGenerations generations) {
        return new Runner(generations);
    }

    static class Runner {

        private static final Logger LOG = LoggerFactory.getLogger(Projection.class);

        private final IndexGenerations generations;

        Runner(IndexGenerations generations) {
            this.generations = generations;
        }

        /** A failure must not end the service: OpenSearch may come back in a second or in an hour. */
        @Scheduled(fixedDelay = 1_000)
        void advance() {
            try {
                generations.advance();
            } catch (RuntimeException e) {
                LOG.warn("The projection does not get on, next try in a second: {}", e.toString());
            }
        }
    }
}
