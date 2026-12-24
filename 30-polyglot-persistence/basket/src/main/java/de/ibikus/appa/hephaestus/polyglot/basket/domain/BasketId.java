package de.ibikus.appa.hephaestus.polyglot.basket.domain;

import java.util.Objects;
import java.util.UUID;

/** Identity of a basket; the client chooses it. */
public record BasketId(UUID value) {

    public BasketId {
        Objects.requireNonNull(value, "value");
    }
}
