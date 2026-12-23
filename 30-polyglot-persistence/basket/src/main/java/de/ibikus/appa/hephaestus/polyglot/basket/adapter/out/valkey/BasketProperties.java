package de.ibikus.appa.hephaestus.polyglot.basket.adapter.out.valkey;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** @param ttl how long an untouched basket lives */
@ConfigurationProperties("basket")
record BasketProperties(Duration ttl) {

    BasketProperties {
        if (!ttl.isPositive()) {
            throw new IllegalArgumentException("basket.ttl must be positive, not " + ttl);
        }
    }
}
