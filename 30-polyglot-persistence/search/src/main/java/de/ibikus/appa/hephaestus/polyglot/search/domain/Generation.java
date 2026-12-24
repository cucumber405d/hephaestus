package de.ibikus.appa.hephaestus.polyglot.search.domain;

import org.jspecify.annotations.Nullable;

/**
 * An index and how far it has followed the catalog.
 *
 * @param lag changes still to read; null as long as the catalog has never sent anything
 */
public record Generation(
        String index, State state, @Nullable Long lag) {

    public enum State {
        BUILDING,
        LIVE
    }
}
