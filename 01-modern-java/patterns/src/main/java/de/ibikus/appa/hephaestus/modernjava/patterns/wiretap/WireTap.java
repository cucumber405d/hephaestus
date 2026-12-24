package de.ibikus.appa.hephaestus.modernjava.patterns.wiretap;

import static java.lang.System.Logger.Level.WARNING;

import java.util.Optional;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Stands in a channel and lets a copy of every message out into a second one. The main channel must not feel it: the
 * copy goes through a bounded queue and a thread of its own, so a slow or failing listener costs copies, never orders.
 * That makes it good for watching and debugging. An audit that may not lose a line needs the outbox instead.
 */
public final class WireTap<M> implements Consumer<M>, AutoCloseable {

    private static final System.Logger LOG = System.getLogger(WireTap.class.getName());

    private final Consumer<? super M> channel;
    private final Consumer<? super M> listener;
    private final BlockingQueue<Optional<M>> copies;
    private final AtomicLong missed = new AtomicLong();
    private final Thread copier;

    public WireTap(Consumer<? super M> channel, Consumer<? super M> listener, int capacity) {
        this.channel = channel;
        this.listener = listener;
        copies = new ArrayBlockingQueue<>(capacity);
        copier = Thread.ofVirtual().name("wire-tap").start(this::copy);
    }

    /** Copy first: a message that breaks the receiver is the one somebody will look for. */
    @Override
    public void accept(M message) {
        if (!copies.offer(Optional.of(message))) {
            missed.incrementAndGet();
        }
        channel.accept(message);
    }

    /** Copies lost because the listener was too slow. */
    public long missed() {
        return missed.get();
    }

    private void copy() {
        try {
            for (var copy = copies.take(); copy.isPresent(); copy = copies.take()) {
                try {
                    listener.accept(copy.get());
                } catch (RuntimeException e) {
                    LOG.log(WARNING, "the listener failed", e);
                }
            }
        } catch (InterruptedException e) {
            // close() was interrupted: the remaining copies are given up
        }
    }

    /** Hands over the copies already taken and waits for the listener. */
    @Override
    public void close() {
        try {
            copies.put(Optional.empty());
            copier.join();
        } catch (InterruptedException e) {
            copier.interrupt();
            Thread.currentThread().interrupt();
        }
    }
}
