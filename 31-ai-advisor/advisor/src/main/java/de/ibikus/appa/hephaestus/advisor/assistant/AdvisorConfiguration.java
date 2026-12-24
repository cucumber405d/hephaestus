package de.ibikus.appa.hephaestus.advisor.assistant;

import java.time.Clock;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class AdvisorConfiguration {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    /** Closed with the context, and closing waits for what is still running. */
    @Bean
    ExecutorService background() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }
}
