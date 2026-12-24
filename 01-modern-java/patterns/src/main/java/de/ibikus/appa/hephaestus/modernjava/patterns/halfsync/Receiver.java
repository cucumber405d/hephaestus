package de.ibikus.appa.hephaestus.modernjava.patterns.halfsync;

import static java.lang.System.Logger.Level.WARNING;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.DatagramChannel;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

/**
 * The asynchronous half: one thread takes readings from the network as they come and puts them into the queue. It
 * waits for the network only, never for the queue and never for the work.
 */
final class Receiver implements AutoCloseable {

    private static final System.Logger LOG = System.getLogger(Receiver.class.getName());

    private final Selector selector = Selector.open();
    private final DatagramChannel sensors = DatagramChannel.open();
    private final ByteBuffer buffer = ByteBuffer.allocate(512);
    private final Predicate<Reading> queue;
    private final AtomicLong received = new AtomicLong();
    private final AtomicLong dropped = new AtomicLong();
    private final Thread loop;
    private volatile boolean closed;

    /** @param queue takes a reading at once, or answers {@code false} at once */
    Receiver(Predicate<Reading> queue) throws IOException {
        this.queue = queue;
        sensors.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
        sensors.configureBlocking(false);
        sensors.register(selector, SelectionKey.OP_READ);
        loop = Thread.ofPlatform().name("receiver").start(this::run);
    }

    int port() throws IOException {
        return ((InetSocketAddress) sensors.getLocalAddress()).getPort();
    }

    long received() {
        return received.get();
    }

    long dropped() {
        return dropped.get();
    }

    private void run() {
        while (!closed) {
            try {
                selector.select(key -> receive());
            } catch (IOException e) {
                LOG.log(WARNING, "cannot receive", e);
            }
        }
    }

    private void receive() {
        try {
            buffer.clear();
            sensors.receive(buffer);
            var reading =
                    Reading.parse(StandardCharsets.UTF_8.decode(buffer.flip()).toString());
            if (!queue.test(reading)) {
                dropped.incrementAndGet();
            }
        } catch (IOException | IllegalArgumentException e) {
            LOG.log(WARNING, "message ignored", e);
        }
        received.incrementAndGet();
    }

    /** When it returns, nothing more goes into the queue. */
    @Override
    public void close() throws IOException {
        closed = true;
        selector.wakeup();
        try {
            loop.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        sensors.close();
        selector.close();
    }
}
