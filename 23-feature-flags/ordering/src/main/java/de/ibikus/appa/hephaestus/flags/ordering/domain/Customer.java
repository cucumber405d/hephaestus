package de.ibikus.appa.hephaestus.flags.ordering.domain;

import org.jspecify.annotations.Nullable;

/**
 * Who places the order, as far as the flags care: the key a gradual rollout hashes and the segment targeting rules
 * read. No authentication here (as in 06): the client sends both as headers.
 */
public record Customer(String id, String segment) {

    public static final String ANONYMOUS = "anonymous";
    public static final String RETAIL = "retail";

    /** Blank or missing values become {@value #ANONYMOUS} and {@value #RETAIL}: one bucket for all of them. */
    public static Customer of(@Nullable String id, @Nullable String segment) {
        return new Customer(
                id == null || id.isBlank() ? ANONYMOUS : id.strip(),
                segment == null || segment.isBlank() ? RETAIL : segment.strip());
    }
}
