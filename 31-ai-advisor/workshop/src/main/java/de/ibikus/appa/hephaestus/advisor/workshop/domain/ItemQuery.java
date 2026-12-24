package de.ibikus.appa.hephaestus.advisor.workshop.domain;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/** What a customer or a model looks for; every part may be left out. */
public record ItemQuery(
        @Nullable String text,
        @Nullable Category category,
        @Nullable BigDecimal maxPrice,
        int limit) {

    public static final int MAX_LIMIT = 10;

    private static final Pattern NOT_A_WORD = Pattern.compile("[^\\p{L}\\p{N}]+");

    /** Words that are in every description and tell nothing. */
    private static final Set<String> FILLERS =
            Set.of("mit", "aus", "für", "und", "der", "die", "das", "den", "ein", "eine", "einen", "bis", "von");

    public ItemQuery {
        limit = Math.clamp(limit, 1, MAX_LIMIT);
    }

    /** The words worth searching for, in lower case; empty when no text was given. */
    public Set<String> words() {
        if (text == null) {
            return Set.of();
        }
        return NOT_A_WORD
                .splitAsStream(text.toLowerCase(Locale.GERMAN))
                .filter(word -> word.length() > 2 && !FILLERS.contains(word))
                .collect(Collectors.toUnmodifiableSet());
    }

    public boolean hasText() {
        return text != null && !text.isBlank();
    }
}
