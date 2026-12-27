package de.ibikus.appa.hephaestus.modernjava.patterns.halfsync;

import static java.lang.System.Logger.Level.ERROR;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.function.Consumer;
import java.util.stream.IntStream;

/**
 * Half-sync/half-async: readings arrive asynchronously, the work on them is plain blocking code, and a bounded queue
 * stands between. Each half is written in the style that suits it. Where both halves can block cheaply, on virtual
 * threads, the asynchronous one is no longer needed; the bounded queue still is, because it limits the work.
 */
public final class FurnaceWatch implements AutoCloseable {

    private static final System.Logger LOG = System.getLogger(FurnaceWatch.class.getName());

    private final BlockingQueue<Optional<Reading>> queue;
    private final Receiver receiver;
    private final List<Thread> workers;
    private final Consumer<Reading> work;

    /** @param work may block: write to a database, call a service */
    public FurnaceWatch(int workers, int queueCapacity, Consumer<Reading> work) throws IOException {
        this.work = work;
        queue = new ArrayBlockingQueue<>(queueCapacity);
        receiver = new Receiver(reading -> queue.offer(Optional.of(reading)));
        this.workers = IntStream.range(0, workers)
                .mapToObj(i -> Thread.ofVirtual().name("keeper-" + i).start(this::keepTheLogbook))
                .toList();
    }

    public int port() throws IOException {
        return receiver.port();
    }

    /** Everything that came in, the dropped and the unreadable included. */
    public long received() {
        return receiver.received();
    }

    /** Readings the workers were too slow for. */
    public long dropped() {
        return receiver.dropped();
    }

    /** The synchronous half: take, work, take the next one. */
    private void keepTheLogbook() {
        try {
            for (var reading = queue.take(); reading.isPresent(); reading = queue.take()) {
                try {
                    work.accept(reading.get());
                } catch (RuntimeException e) {
                    LOG.log(ERROR, "work failed: " + reading.get(), e);
                }
            }
        } catch (InterruptedException e) {
            // close() was interrupted: the rest of the queue is given up
        }
    }

    /** First the receiver, then the workers: what is in the queue is still worked on. */
    @Override
    public void close() throws IOException {
        receiver.close();
        try {
            for (int i = 0; i < workers.size(); i++) {
                queue.put(Optional.empty());
            }
            for (var worker : workers) {
                worker.join();
            }
        } catch (InterruptedException e) {
            workers.forEach(Thread::interrupt);
            Thread.currentThread().interrupt();
        }
    }
}
