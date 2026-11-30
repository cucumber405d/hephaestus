package de.ibikus.appa.hephaestus.wf.ordering.adapter.in.schedule;

import de.ibikus.appa.hephaestus.wf.ordering.application.OrderService;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The gap between "order committed" and "workflow started": if the start failed (Temporal down), the order stays
 * PENDING without a saga. This poller starts it later; a duplicate start is rejected by Temporal and is harmless.
 */
@Component
@ConditionalOnProperty(name = "orders.rescue.enabled", havingValue = "true", matchIfMissing = true)
class StalePendingRescuer {

    private static final Logger LOG = LoggerFactory.getLogger(StalePendingRescuer.class);

    private final OrderService orders;
    private final Duration staleAfter;

    StalePendingRescuer(OrderService orders, @Value("${orders.rescue.stale-after:1m}") Duration staleAfter) {
        this.orders = orders;
        this.staleAfter = staleAfter;
    }

    @Scheduled(fixedDelayString = "${orders.rescue.interval:30s}", initialDelayString = "${orders.rescue.interval:30s}")
    void rescue() {
        var started = orders.rescue(staleAfter);
        if (started > 0) {
            LOG.info("Rescuer: (re)started the workflows of {} pending orders", started);
        }
    }
}
