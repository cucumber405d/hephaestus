package de.ibikus.appa.hephaestus.modernjava.patterns.pipesfilters;

import static java.lang.System.Logger.Level.WARNING;

import java.util.function.Function;

/**
 * Filters joined by pipes, each on a virtual thread of its own. The order of the filters is decided here and nowhere
 * else. A {@code Stream} does the same in one thread and is enough for most cases; the pipes pay off when the filters
 * wait for something, or when they live in different processes and the pipe is a topic of a broker.
 */
public final class Pipeline<I, O> {

    private static final System.Logger LOG = System.getLogger(Pipeline.class.getName());
    private static final int CAPACITY = 4;

    private final Function<Pipe<O>, Pipe<I>> connect;

    private Pipeline(Function<Pipe<O>, Pipe<I>> connect) {
        this.connect = connect;
    }

    public static <I, O> Pipeline<I, O> of(Filter<I, O> filter) {
        return new Pipeline<>(out -> start(filter, out));
    }

    public <R> Pipeline<I, R> then(Filter<O, R> filter) {
        return new Pipeline<>(out -> connect.apply(start(filter, out)));
    }

    /** Starts the filters in front of {@code end}; the answer is the pipe to write into. */
    public Pipe<I> into(Pipe<O> end) {
        return connect.apply(end);
    }

    private static <I, O> Pipe<I> start(Filter<I, O> filter, Pipe<O> out) {
        var in = new Pipe<I>(CAPACITY);
        Thread.ofVirtual().start(() -> {
            for (var message = in.receive(); message.isPresent(); message = in.receive()) {
                try {
                    filter.apply(message.get(), out::send);
                } catch (RuntimeException e) { // a real one would send the message to a dead letter channel
                    LOG.log(WARNING, "message dropped: " + message.get(), e);
                }
            }
            out.close();
        });
        return in;
    }
}
