package de.ibikus.appa.hephaestus.restservice.catalog.domain;

import org.jspecify.annotations.Nullable;

/** Validation helpers for text fields shared by the domain types. */
final class Texts {

    private Texts() {}

    /** Strips the value and requires 1..maxLength characters. */
    static String required(@Nullable String value, String field, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new InvalidValueException(field + " must not be blank");
        }
        var stripped = value.strip();
        if (stripped.length() > maxLength) {
            throw new InvalidValueException(field + " must be at most " + maxLength + " characters");
        }
        return stripped;
    }

    /** Null stays null; otherwise at most maxLength characters. */
    static @Nullable String optional(@Nullable String value, String field, int maxLength) {
        if (value != null && value.length() > maxLength) {
            throw new InvalidValueException(field + " must be at most " + maxLength + " characters");
        }
        return value;
    }
}
