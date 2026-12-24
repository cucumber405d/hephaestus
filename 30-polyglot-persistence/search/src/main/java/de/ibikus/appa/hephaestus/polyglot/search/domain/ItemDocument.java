package de.ibikus.appa.hephaestus.polyglot.search.domain;

import java.math.BigDecimal;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** What the search knows of an item. The version is the catalog's: it decides which of two changes is newer. */
public record ItemDocument(
        UUID id,
        String name,
        @Nullable String description,
        String category,
        BigDecimal priceAmount,
        String priceCurrency,
        long version) {}
