package de.ibikus.appa.hephaestus.polyglot.catalog.domain;

import org.jspecify.annotations.Nullable;

/** @param category only items of this category; the facets still count all of them */
public record SearchQuery(String text, @Nullable Category category, int limit) {

    public static final int MAX_LIMIT = 100;
    private static final int MAX_TEXT = 200;

    public SearchQuery {
        text = text.strip();
        if (text.isEmpty() || text.length() > MAX_TEXT) {
            throw new InvalidValueException("q must have 1 to " + MAX_TEXT + " characters");
        }
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new InvalidValueException("limit must be between 1 and " + MAX_LIMIT);
        }
    }
}
