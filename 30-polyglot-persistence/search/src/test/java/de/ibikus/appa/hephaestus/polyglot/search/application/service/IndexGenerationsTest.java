package de.ibikus.appa.hephaestus.polyglot.search.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.ibikus.appa.hephaestus.polyglot.search.application.port.out.ChangeFeed;
import de.ibikus.appa.hephaestus.polyglot.search.application.port.out.ChangeFeeds;
import de.ibikus.appa.hephaestus.polyglot.search.application.port.out.ItemIndex;
import de.ibikus.appa.hephaestus.polyglot.search.domain.FeedProgress;
import de.ibikus.appa.hephaestus.polyglot.search.domain.Generation;
import de.ibikus.appa.hephaestus.polyglot.search.domain.IndexUnavailableException;
import de.ibikus.appa.hephaestus.polyglot.search.domain.ItemChange;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class IndexGenerationsTest {

    private static final String OLD = "items-20261224000000000";
    private static final String NEW = "items-20261224010000000";

    private final ItemIndex index = mock(ItemIndex.class);
    private final Feeds feeds = new Feeds();
    private final IndexGenerations generations =
            new IndexGenerations(index, feeds, Clock.fixed(Instant.parse("2026-12-24T01:00:00Z"), ZoneOffset.UTC));

    @Test
    void goesOnWithTheLiveIndexAfterARestart() {
        startWith(OLD);

        verify(index, never()).create(anyString());
        verify(index).deleteAllExcept(OLD);
        assertThat(feeds.open).containsOnlyKeys(OLD);
        feeds.progress(OLD, 7, 9);
        assertThat(generations.current()).isEqualTo(new Generation(OLD, Generation.State.LIVE, 2L));
    }

    @Test
    void withoutALiveIndexItBuildsOne() {
        when(index.live()).thenReturn(Optional.empty());

        generations.advance();

        verify(index).create(NEW);
        verify(index, never()).makeLive(anyString());
        assertThat(generations.current()).isEqualTo(new Generation(NEW, Generation.State.BUILDING, null));
    }

    @Test
    void writesOfAGenerationGoToItsOwnIndex() {
        startWith(OLD);
        generations.rebuild();
        var changes = List.<ItemChange>of(new ItemChange.Delete(UUID.randomUUID()));

        feeds.sinks.get(OLD).accept(changes);
        verify(index).apply(OLD, changes);
        verify(index, never()).apply(NEW, changes);

        feeds.sinks.get(NEW).accept(changes);
        verify(index).apply(NEW, changes);
    }

    @Test
    void goesLiveWhenItHasReachedTheEndSeenBefore() {
        startWith(OLD);
        generations.rebuild();

        feeds.progress(NEW, 0, 100);
        generations.advance();
        // The catalog keeps writing: the lag never becomes 0, and that must not hold it up forever
        feeds.progress(NEW, 90, 110);
        generations.advance();
        verify(index, never()).makeLive(anyString());
        feeds.progress(NEW, 112, 120);
        generations.advance();

        var order = inOrder(index);
        order.verify(index).makeLive(NEW);
        order.verify(index).deleteAllExcept(NEW);
        assertThat(feeds.open).containsOnlyKeys(NEW);
        assertThat(generations.current()).isEqualTo(new Generation(NEW, Generation.State.LIVE, 8L));
    }

    @Test
    void doesNotGoLiveBeforeTheCatalogHasSentAnything() {
        when(index.live()).thenReturn(Optional.empty());
        generations.advance();

        generations.advance();
        generations.advance();

        verify(index, never()).makeLive(anyString());
    }

    @Test
    void askedTwiceItBuildsOnce() {
        startWith(OLD);

        var first = generations.rebuild();
        var second = generations.rebuild();

        assertThat(second).isEqualTo(first);
        verify(index).create(NEW);
    }

    @Test
    void failedSwitchIsRepeated() {
        startWith(OLD);
        generations.rebuild();
        doThrow(new IndexUnavailableException("away")).doNothing().when(index).makeLive(NEW);
        feeds.progress(NEW, 5, 5);
        generations.advance();

        assertThatThrownBy(generations::advance).isInstanceOf(IndexUnavailableException.class);
        assertThat(feeds.open).containsOnlyKeys(OLD, NEW);
        assertThat(generations.current().state()).isEqualTo(Generation.State.BUILDING);

        generations.advance();
        assertThat(generations.current()).isEqualTo(new Generation(NEW, Generation.State.LIVE, 0L));
        assertThat(feeds.open).containsOnlyKeys(NEW);
    }

    @Test
    void leftoversThatCannotBeDeletedDoNotStopTheNewGeneration() {
        startWith(OLD);
        generations.rebuild();
        doThrow(new IndexUnavailableException("away")).when(index).deleteAllExcept(NEW);
        feeds.progress(NEW, 5, 5);
        generations.advance();

        generations.advance();

        assertThat(generations.current().state()).isEqualTo(Generation.State.LIVE);
    }

    @Test
    void startsLaterWhenOpenSearchWasAwayAtTheStart() {
        when(index.live())
                .thenThrow(new IndexUnavailableException("OpenSearch is away"))
                .thenReturn(Optional.of(OLD));

        assertThatThrownBy(generations::advance).isInstanceOf(IndexUnavailableException.class);
        assertThatThrownBy(generations::current).isInstanceOf(IndexUnavailableException.class);
        generations.advance();

        assertThat(feeds.open).containsOnlyKeys(OLD);
        assertThat(generations.current().state()).isEqualTo(Generation.State.LIVE);
    }

    private void startWith(String live) {
        when(index.live()).thenReturn(Optional.of(live));
        generations.advance();
    }

    /** Feeds whose progress the test decides. */
    private static class Feeds implements ChangeFeeds {

        final Map<String, FeedProgress> open = new LinkedHashMap<>();
        final Map<String, Consumer<List<ItemChange>>> sinks = new LinkedHashMap<>();
        private static final FeedProgress NOTHING = new FeedProgress(Map.of(), Map.of());

        void progress(String reader, long position, long end) {
            open.put(reader, new FeedProgress(Map.of(0, position), Map.of(0, end)));
        }

        @Override
        public ChangeFeed open(String reader, Consumer<List<ItemChange>> sink) {
            open.put(reader, NOTHING);
            sinks.put(reader, sink);
            return new ChangeFeed() {

                @Override
                public Optional<FeedProgress> progress() {
                    return Optional.of(open.get(reader)).filter(progress -> progress != NOTHING);
                }

                @Override
                public void close() {
                    open.remove(reader);
                }
            };
        }
    }
}
