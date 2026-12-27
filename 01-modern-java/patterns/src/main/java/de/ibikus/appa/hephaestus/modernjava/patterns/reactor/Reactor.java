package de.ibikus.appa.hephaestus.modernjava.patterns.reactor;

import static java.lang.System.Logger.Level.ERROR;
import static java.lang.System.Logger.Level.WARNING;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.ServerSocketChannel;
import java.util.function.Supplier;

/**
 * One thread waits for all connections at once and calls the handler of whichever is ready: the heart of Netty, Redis
 * and nginx. Listens on a free port of the loopback interface. Accepting is a handler like any other. New services
 * reach for a virtual thread per connection; the JDK then runs a loop like this one underneath.
 */
public final class Reactor implements AutoCloseable {

    private static final System.Logger LOG = System.getLogger(Reactor.class.getName());

    private final Selector selector = Selector.open();
    private final ServerSocketChannel server = ServerSocketChannel.open();
    private final Supplier<Handler> handlers;
    private final int port;
    private final Thread loop;
    private volatile boolean closed;

    /** Every connection gets a handler of its own. */
    public Reactor(Supplier<Handler> handlers) throws IOException {
        this.handlers = handlers;
        server.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
        port = ((InetSocketAddress) server.getLocalAddress()).getPort();
        server.configureBlocking(false);
        server.register(selector, SelectionKey.OP_ACCEPT, (Handler) this::accept);
        loop = Thread.ofPlatform().name("reactor").start(this::run);
    }

    public int port() {
        return port;
    }

    private void run() {
        try {
            while (!closed) {
                selector.select(Reactor::dispatch);
            }
            for (var key : selector.keys()) {
                key.channel().close();
            }
            selector.close();
        } catch (IOException e) {
            LOG.log(ERROR, "the reactor stopped", e);
        }
    }

    private static void dispatch(SelectionKey key) {
        try {
            ((Handler) key.attachment()).ready(key);
        } catch (IOException | RuntimeException e) { // costs this connection, not the loop
            LOG.log(WARNING, "connection dropped", e);
            try {
                key.channel().close();
            } catch (IOException suppressed) {
                LOG.log(WARNING, "cannot close", suppressed);
            }
        }
    }

    private void accept(SelectionKey key) throws IOException {
        var client = server.accept();
        if (client != null) {
            client.configureBlocking(false);
            client.register(selector, SelectionKey.OP_READ, handlers.get());
        }
    }

    /** Closes the open connections too. */
    @Override
    public void close() {
        closed = true;
        selector.wakeup();
        try {
            loop.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
