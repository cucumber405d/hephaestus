package de.ibikus.appa.hephaestus.modernjava.patterns.workerthread;

import static java.lang.System.Logger.Level.ERROR;

import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.stream.IntStream;

/**
 * A fixed crew of worker threads behind a bounded queue: what a {@code ThreadPoolExecutor} is made of. Production code
 * takes the executor; and where a job mostly waits for I/O, a virtual thread per job needs no crew at all. A crew
 * remains the right picture for a limited resource such as processor cores.
 */
public final class ForgeCrew implements AutoCloseable {

    private static final System.Logger LOG = System.getLogger(ForgeCrew.class.getName());

    /** Tells one worker to go home; compared by identity. */
    private static final Runnable GO_HOME = new Runnable() {
        @Override
        public void run() {}
    };

    private final BlockingQueue<Runnable> jobs;
    private final List<Thread> workers;
    private boolean closed;

    public ForgeCrew(int size, int queueCapacity) {
        jobs = new ArrayBlockingQueue<>(queueCapacity);
        workers = IntStream.rangeClosed(1, size)
                .mapToObj(i -> Thread.ofPlatform().name("smith-" + i).start(this::work))
                .toList();
    }

    /** Accepts the job, or answers {@code false} at once when the queue is full or the crew is closing. */
    public synchronized boolean offer(Runnable job) {
        return !closed && jobs.offer(job);
    }

    // tag::work[]
    private void work() {
        while (true) {
            Runnable job;
            try {
                job = jobs.take();
            } catch (InterruptedException e) {
                continue; // a leftover interrupt of the previous job: not a reason to go home
            }
            if (job == GO_HOME) {
                return;
            }
            try {
                job.run();
            } catch (Throwable e) { // a broken blade must not cost the crew a smith
                LOG.log(ERROR, "job failed", e);
            }
        }
    }
    // end::work[]

    /**
     * Takes no new jobs, finishes the accepted ones and waits for the workers; an interrupt does not shorten the wait.
     * Must not be called from a job: a worker cannot wait for itself.
     */
    @Override
    public void close() {
        boolean first;
        synchronized (this) {
            first = !closed;
            closed = true;
        }
        // nothing is queued after "closed", so every accepted job stands before the signals
        if (first) {
            workers.forEach(worker -> uninterruptibly(() -> jobs.put(GO_HOME)));
        }
        workers.forEach(worker -> uninterruptibly(worker::join));
    }

    private static void uninterruptibly(BlockingCall call) {
        boolean interrupted = false;
        while (true) {
            try {
                call.run();
                break;
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private interface BlockingCall {
        void run() throws InterruptedException;
    }
}
