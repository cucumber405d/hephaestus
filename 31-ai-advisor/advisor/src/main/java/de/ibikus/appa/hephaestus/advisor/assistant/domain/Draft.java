package de.ibikus.appa.hephaestus.advisor.assistant.domain;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** What the model has written, before anybody has checked it. */
public record Draft(
        boolean answerable,
        String text,
        List<String> sources,
        List<String> items,
        @Nullable Wish wish) {

    /** Whether the answer rests on this section or item, whichever list the model has put it in. */
    public boolean names(String id) {
        return sources.contains(id) || items.contains(id);
    }

    /** The model has returned something that is not an answer; the check rejects it like any other bad one. */
    public static Draft unreadable() {
        return new Draft(true, "", List.of(), List.of(), null);
    }

    /** The evidence does not hold the answer. */
    public static Draft unknown() {
        return new Draft(false, "", List.of(), List.of(), null);
    }
}
