package de.ibikus.appa.hephaestus.modernjava.patterns.iterator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import org.junit.jupiter.api.Test;

class OrderArchiveTest {

    private static final List<List<String>> PAGES = List.of(List.of("A-1", "A-2"), List.of(), List.of("A-3"));

    private final List<Integer> requested = new ArrayList<>();
    private final OrderArchive archive = new OrderArchive(number -> {
        requested.add(number);
        return new Page(PAGES.get(number), number == PAGES.size() - 1);
    });

    @Test
    void theLoopSeesOrdersNotPages() {
        var seen = new ArrayList<String>();
        for (String order : archive) {
            seen.add(order);
        }

        assertThat(seen).containsExactly("A-1", "A-2", "A-3");
        assertThat(requested).containsExactly(0, 1, 2);
    }

    @Test
    void aPageIsLoadedOnlyWhenItIsNeeded() {
        var orders = archive.iterator();
        assertThat(requested).isEmpty();

        orders.next();
        orders.next();
        assertThat(requested).containsExactly(0);
    }

    @Test
    void theStreamIsAsLazyAsTheIterator() {
        assertThat(archive.stream().limit(2)).containsExactly("A-1", "A-2");
        assertThat(requested).containsExactly(0);
    }

    @Test
    void twoIteratorsDoNotDisturbEachOther() {
        var first = archive.iterator();
        var second = archive.iterator();

        assertThat(first.next()).isEqualTo("A-1");
        assertThat(second.next()).isEqualTo("A-1");
        assertThat(first.next()).isEqualTo("A-2");
    }

    @Test
    void askingPastTheEndFails() {
        var orders = archive.iterator();
        orders.forEachRemaining(order -> {});

        assertThat(orders.hasNext()).isFalse();
        assertThatThrownBy(orders::next).isInstanceOf(NoSuchElementException.class);
    }
}
