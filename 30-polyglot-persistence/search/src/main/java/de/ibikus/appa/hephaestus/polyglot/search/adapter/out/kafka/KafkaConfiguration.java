package de.ibikus.appa.hephaestus.polyglot.search.adapter.out.kafka;

import org.apache.kafka.clients.admin.Admin;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;

@Configuration(proxyBeanMethods = false)
class KafkaConfiguration {

    /**
     * Never gives up and never skips: an item missing from the index shows nowhere, a projection that stands still
     * shows in its lag and, by {@link LoudRetries}, in the log. OpenSearch may be away for hours, Kafka keeps the
     * changes meanwhile.
     */
    @Bean
    DefaultErrorHandler kafkaErrorHandler() {
        var backOff = new ExponentialBackOff(1_000, 2.0);
        backOff.setMaxInterval(10_000);
        var handler = new DefaultErrorHandler(backOff);
        handler.setRetryListeners(new LoudRetries());
        return handler;
    }

    @Bean
    Admin progressAdmin(KafkaAdmin kafkaAdmin) {
        return Admin.create(kafkaAdmin.getConfigurationProperties());
    }
}
