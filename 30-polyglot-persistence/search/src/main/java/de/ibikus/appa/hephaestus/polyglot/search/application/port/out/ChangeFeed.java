package de.ibikus.appa.hephaestus.polyglot.search.application.port.out;

import de.ibikus.appa.hephaestus.polyglot.search.domain.FeedProgress;
import java.util.Optional;

/** One reader of the changes. */
public interface ChangeFeed {

    /** Empty as long as there is nothing to read from: the catalog has never sent a change. */
    Optional<FeedProgress> progress();

    /** Stops reading and forgets how far it was. */
    void close();
}
