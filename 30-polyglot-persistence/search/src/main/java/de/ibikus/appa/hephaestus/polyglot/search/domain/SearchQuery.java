package de.ibikus.appa.hephaestus.polyglot.search.domain;

import org.jspecify.annotations.Nullable;

/** @param category only items of this category; the facets still count all of them */
public record SearchQuery(String text, @Nullable String category, int limit) {

    public static final int MAX_LIMIT = 100;
    private static final int MAX_TEXT = 200;

    public SearchQuery {
        text = text.strip();
        if (text.isEmpty() || text.length() > MAX_TEXT) {
            throw new InvalidQueryException("q must have 1 to " + MAX_TEXT + " characters");
        }
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new InvalidQueryException("limit must be between 1 and " + MAX_LIMIT);
        }
    }
}
