package de.ibikus.appa.hephaestus.polyglot.search;

import de.ibikus.appa.hephaestus.polyglot.search.application.service.IndexGenerations;
import java.time.Clock;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** Starts the projection with the service and lets it look once a second whether a new generation has caught up. */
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

    static class Runner implements ApplicationRunner {

        private final IndexGenerations generations;

        Runner(IndexGenerations generations) {
            this.generations = generations;
        }

        @Override
        public void run(ApplicationArguments arguments) {
            generations.start();
        }

        @Scheduled(fixedDelay = 1_000)
        void advance() {
            generations.advance();
        }
    }
}
