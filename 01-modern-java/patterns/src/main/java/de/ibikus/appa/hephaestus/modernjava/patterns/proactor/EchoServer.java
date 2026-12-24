package de.ibikus.appa.hephaestus.modernjava.patterns.proactor;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.channels.AsynchronousChannelGroup;
import java.nio.channels.AsynchronousServerSocketChannel;
import java.nio.channels.AsynchronousSocketChannel;
import java.nio.channels.CompletionHandler;

/**
 * Sends back what it receives, on a free port of the loopback interface. No thread waits for a client: accept, read
 * and write are started, and a thread of the group is needed only for the moment when a result is handed over. Today
 * a virtual thread per connection gives the same economy with plain blocking code; the callbacks remain where such
 * threads are not available.
 */
public final class EchoServer implements AutoCloseable {

    private final AsynchronousChannelGroup group;
    private final AsynchronousServerSocketChannel server;
    private final int port;

    public EchoServer(int threads) throws IOException {
        group = AsynchronousChannelGroup.withFixedThreadPool(
                threads, Thread.ofPlatform().name("echo-", 0).factory());
        server = AsynchronousServerSocketChannel.open(group)
                .bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
        port = ((InetSocketAddress) server.getLocalAddress()).getPort();
        acceptNext();
    }

    public int port() {
        return port;
    }

    private void acceptNext() {
        server.accept(null, new CompletionHandler<AsynchronousSocketChannel, Void>() {
            @Override
            public void completed(AsynchronousSocketChannel client, Void attachment) {
                acceptNext();
                new Connection(client).read();
            }

            @Override
            public void failed(Throwable e, Void attachment) {
                // the server is closing; a real one would log other causes and go on accepting
            }
        });
    }

    /** Closes the open connections too. */
    @Override
    public void close() throws IOException {
        server.close();
        group.shutdownNow();
    }
}
