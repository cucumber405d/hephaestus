package de.ibikus.appa.hephaestus.polyglot.search.adapter.in.kafka;

import de.ibikus.appa.hephaestus.polyglot.search.application.port.out.ItemIndex;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;

/** The index is a projection of the topic: first there is an index, then the topic is read. */
@Configuration(proxyBeanMethods = false)
class Projection {

    private static final String FIRST_INDEX = "items-1";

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
    @ConditionalOnProperty(name = "search.projection.enabled", havingValue = "true", matchIfMissing = true)
    ApplicationRunner startProjection(ItemIndex index, KafkaListenerEndpointRegistry listeners) {
        return (ApplicationArguments arguments) -> {
            if (index.live().isEmpty()) {
                index.create(FIRST_INDEX);
                index.makeLive(FIRST_INDEX);
            }
            var listener = listeners.getListenerContainer(ItemChangeListener.ID);
            if (listener == null) {
                throw new IllegalStateException("No listener " + ItemChangeListener.ID);
            }
            listener.start();
        };
    }
}
