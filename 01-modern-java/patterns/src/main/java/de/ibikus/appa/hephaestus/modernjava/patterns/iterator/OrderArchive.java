package de.ibikus.appa.hephaestus.modernjava.patterns.iterator;

import java.util.Collections;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.function.IntFunction;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/**
 * Old orders behind an API that answers page by page. The caller writes an ordinary {@code for} loop; a page is loaded
 * only when the loop reaches it.
 */
public final class OrderArchive implements Iterable<String> {

    private final IntFunction<Page> pages;

    public OrderArchive(IntFunction<Page> pages) {
        this.pages = pages;
    }

    @Override
    public Iterator<String> iterator() {
        return new Orders();
    }

    /** The same iterator as a stream; {@code limit} keeps later pages unloaded. */
    public Stream<String> stream() {
        return StreamSupport.stream(spliterator(), false);
    }

    // tag::iterator[]
    private final class Orders implements Iterator<String> {

        private Iterator<String> current = Collections.emptyIterator();
        private int nextPage;
        private boolean lastLoaded;

        @Override
        public boolean hasNext() {
            while (!current.hasNext() && !lastLoaded) {
                Page page = pages.apply(nextPage++);
                current = page.orders().iterator();
                lastLoaded = page.last();
            }
            return current.hasNext();
        }

        @Override
        public String next() {
            if (!hasNext()) {
                throw new NoSuchElementException();
            }
            return current.next();
        }
    }
    // end::iterator[]
}
