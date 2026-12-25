package de.ibikus.appa.hephaestus.modernjava.patterns.actor;

import static java.lang.System.Logger.Level.ERROR;

import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.Consumer;

/**
 * A mailbox and one virtual thread that takes the messages out one after another. The behaviour runs in that thread
 * only, so the state behind it needs no lock. The rest is missing on purpose: Akka and Apache Pekko add supervision,
 * addresses in other processes and limits for the mailbox. This one grows as long as there is memory.
 */
public final class Actor<M> implements AutoCloseable {

    private static final System.Logger LOG = System.getLogger(Actor.class.getName());

    private final BlockingQueue<Optional<M>> mailbox = new LinkedBlockingQueue<>();
    private final Consumer<? super M> behaviour;
    private final Thread thread;
    private boolean closed;

    public Actor(Consumer<? super M> behaviour) {
        this.behaviour = behaviour;
        thread = Thread.ofVirtual().start(this::live);
    }

    /** Leaves the message and returns at once; {@code false} if the actor is closed. */
    public synchronized boolean tell(M message) {
        return !closed && mailbox.offer(Optional.of(message));
    }

    private void live() {
        try {
            for (var message = mailbox.take(); message.isPresent(); message = mailbox.take()) {
                try {
                    behaviour.accept(message.get());
                } catch (RuntimeException e) {
                    LOG.log(ERROR, "message failed: " + message.get(), e);
                }
            }
        } catch (InterruptedException e) {
            // close() was interrupted: the rest of the mailbox is given up
        }
    }

    /** Handles the messages already in the mailbox. Must not be called by the actor itself. */
    @Override
    public void close() {
        synchronized (this) {
            if (!closed) {
                closed = true;
                mailbox.add(Optional.empty());
            }
        }
        try {
            thread.join();
        } catch (InterruptedException e) {
            thread.interrupt();
            Thread.currentThread().interrupt();
        }
    }
}
