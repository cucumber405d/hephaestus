package de.ibikus.appa.hephaestus.contracts.forge.application;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * The quote a work order request refers to: which one, the price Ordering accepted (-1 when it sent none) and when
 * Ordering accepted the order (null before contract 1.2.0).
 */
public record QuoteRef(
        String quoteId, long priceCents, @Nullable Instant acceptedAt) {

    public QuoteRef(String quoteId, long priceCents) {
        this(quoteId, priceCents, null);
    }
}
