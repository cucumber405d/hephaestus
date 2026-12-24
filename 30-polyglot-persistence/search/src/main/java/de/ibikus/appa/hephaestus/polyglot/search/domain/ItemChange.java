package de.ibikus.appa.hephaestus.polyglot.search.domain;

import java.util.UUID;

/** One change of the catalog as the search sees it. */
public sealed interface ItemChange {

    UUID id();

    /** The item exists and looks like this. */
    record Upsert(ItemDocument document) implements ItemChange {

        @Override
        public UUID id() {
            return document.id();
        }
    }

    /** The item is gone. */
    record Delete(UUID id) implements ItemChange {}
}
