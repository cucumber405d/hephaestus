package de.ibikus.appa.hephaestus.modernjava.patterns.pipesfilters;

import java.util.Optional;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

/** Joins two filters. Bounded: whoever writes faster than the other side reads has to wait. */
public final class Pipe<T> implements AutoCloseable {

    private final BlockingQueue<Optional<T>> messages;

    public Pipe(int capacity) {
        messages = new ArrayBlockingQueue<>(capacity);
    }

    public void send(T message) {
        put(Optional.of(message));
    }

    /** Nothing more will come; the reader still gets what is in the pipe. */
    @Override
    public void close() {
        put(Optional.empty());
    }

    /** Waits for the next message; empty after the last one. */
    public Optional<T> receive() {
        try {
            return messages.take();
        } catch (InterruptedException e) {
            throw interrupted(e);
        }
    }

    private void put(Optional<T> message) {
        try {
            messages.put(message);
        } catch (InterruptedException e) {
            throw interrupted(e);
        }
    }

    private static IllegalStateException interrupted(InterruptedException e) {
        Thread.currentThread().interrupt();
        return new IllegalStateException("Interrupted at a pipe", e);
    }
}
