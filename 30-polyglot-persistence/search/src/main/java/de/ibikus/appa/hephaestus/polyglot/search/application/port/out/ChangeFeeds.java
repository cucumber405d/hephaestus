package de.ibikus.appa.hephaestus.polyglot.search.application.port.out;

import de.ibikus.appa.hephaestus.polyglot.search.domain.ItemChange;
import java.util.List;
import java.util.function.Consumer;

/** The catalog's changes, readable from their beginning by as many readers as needed. */
public interface ChangeFeeds {

    /**
     * Starts reading in the background and gives the changes to the sink, in their order. A reader that is known by its
     * name goes on where it stopped, a new one begins at the first change. A sink that throws gets the same changes again.
     */
    ChangeFeed open(String reader, Consumer<List<ItemChange>> sink);
}
