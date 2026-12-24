package de.ibikus.appa.hephaestus.polyglot.search.domain;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * @param total items found, also those beyond the limit
 * @param facets items found by category, before the category filter
 */
public record SearchResult(long total, Map<String, Long> facets, List<Hit> items) {

    public record Hit(UUID id, String name, String category, double score) {}
}
