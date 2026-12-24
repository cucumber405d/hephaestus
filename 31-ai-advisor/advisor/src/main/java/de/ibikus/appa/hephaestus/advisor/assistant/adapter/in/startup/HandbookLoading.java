package de.ibikus.appa.hephaestus.advisor.assistant.adapter.in.startup;

import de.ibikus.appa.hephaestus.advisor.assistant.HandbookProperties;
import de.ibikus.appa.hephaestus.advisor.assistant.application.port.out.Handbook;
import de.ibikus.appa.hephaestus.advisor.assistant.application.service.HandbookService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Reads the handbook in the background until it has worked once: the service starts without the model too. */
@Component
@ConditionalOnBooleanProperty(name = "advisor.handbook.load", matchIfMissing = true)
class HandbookLoading {

    private static final Logger LOG = LoggerFactory.getLogger(HandbookLoading.class);

    private final HandbookProperties properties;
    private final Handbook handbook;
    private final HandbookService service;
    private final Thread thread = Thread.ofVirtual().name("handbook").unstarted(this::loadUntilDone);

    HandbookLoading(HandbookProperties properties, Handbook handbook, HandbookService service) {
        this.properties = properties;
        this.handbook = handbook;
        this.service = service;
    }

    @EventListener(ApplicationReadyEvent.class)
    void start() {
        thread.start();
    }

    @EventListener(ContextClosedEvent.class)
    void stop() {
        thread.interrupt();
    }

    private void loadUntilDone() {
        while (!Thread.currentThread().isInterrupted()) {
            try {
                service.load(handbook.pages());
                return;
            } catch (RuntimeException e) {
                LOG.warn("The handbook is not loaded, next try in {}: {}", properties.retry(), e.toString());
            }
            try {
                Thread.sleep(properties.retry());
            } catch (InterruptedException e) {
                return;
            }
        }
    }
}
