package de.ibikus.appa.hephaestus.polyglot.search.application.service;

import de.ibikus.appa.hephaestus.polyglot.search.application.port.out.ChangeFeed;
import de.ibikus.appa.hephaestus.polyglot.search.application.port.out.ChangeFeeds;
import de.ibikus.appa.hephaestus.polyglot.search.application.port.out.ItemIndex;
import de.ibikus.appa.hephaestus.polyglot.search.domain.FeedProgress;
import de.ibikus.appa.hephaestus.polyglot.search.domain.Generation;
import de.ibikus.appa.hephaestus.polyglot.search.domain.IndexUnavailableException;
import java.time.Clock;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The index is disposable: a new generation is built from the catalog's changes next to the live one, which goes on
 * answering and following. When the new one has caught up, the alias moves to it and the old one is deleted. For one
 * running instance of the service; several would have to agree on who builds.
 */
@Service
public class IndexGenerations {

    private static final Logger LOG = LoggerFactory.getLogger(IndexGenerations.class);
    private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS");

    private record Running(String index, ChangeFeed feed) {}

    private final ItemIndex index;
    private final ChangeFeeds feeds;
    private final Clock clock;

    // Written by synchronized methods; current() reads them without waiting for a switch in progress
    private volatile @Nullable Running live;
    private volatile @Nullable Running building;
    private @Nullable Map<Integer, Long> endSeenBefore;

    public IndexGenerations(ItemIndex index, ChangeFeeds feeds, Clock clock) {
        this.index = index;
        this.feeds = feeds;
        this.clock = clock;
    }

    /** Goes on with the live index, or builds the first one. */
    private void start() {
        var found = index.live();
        if (found.isPresent()) {
            // Also what an interrupted rebuild has left behind
            index.deleteAllExcept(found.get());
            live = follow(found.get());
        } else {
            rebuild();
        }
    }

    /** Starts a new generation; if one is being built already, that one goes on. */
    public synchronized Generation rebuild() {
        var running = building;
        if (running == null) {
            var name = ItemIndex.ALIAS + "-" + NAME.format(clock.instant().atOffset(ZoneOffset.UTC));
            index.create(name);
            running = follow(name);
            endSeenBefore = null;
            building = running;
            LOG.info("Building {} from the beginning of the catalog's changes", name);
        }
        return new Generation(running.index(), Generation.State.BUILDING, lag(running));
    }

    /**
     * Called again and again: starts the projection, also when OpenSearch or Kafka come later than this service, and
     * moves the alias once a new generation has caught up.
     */
    public synchronized void advance() {
        var running = building;
        if (running == null) {
            if (live == null) {
                start();
            }
            return;
        }
        var progress = running.feed().progress();
        if (progress.isEmpty()) {
            return;
        }
        // The end of the last look, not of this one: under constant writes the lag never becomes 0
        if (endSeenBefore == null || !progress.get().reached(endSeenBefore)) {
            endSeenBefore = progress.get().ends();
            return;
        }
        index.makeLive(running.index());
        var old = live;
        live = running;
        building = null;
        LOG.info("{} is live", running.index());
        if (old != null) {
            old.feed().close();
        }
        try {
            index.deleteAllExcept(running.index());
        } catch (RuntimeException e) {
            // Only space: the next start or the next switch deletes them
            LOG.warn("Old generations are not deleted yet: {}", e.getMessage());
        }
    }

    /** The generation being built, otherwise the live one. */
    public Generation current() {
        var running = building;
        if (running != null) {
            return new Generation(running.index(), Generation.State.BUILDING, lag(running));
        }
        running = live;
        if (running == null) {
            throw new IndexUnavailableException("The projection has not started yet");
        }
        return new Generation(running.index(), Generation.State.LIVE, lag(running));
    }

    private Running follow(String name) {
        return new Running(name, feeds.open(name, changes -> index.apply(name, changes)));
    }

    private static @Nullable Long lag(Running running) {
        return running.feed().progress().map(FeedProgress::lag).orElse(null);
    }
}
