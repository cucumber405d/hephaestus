package de.ibikus.appa.hephaestus.modernjava.patterns.reactor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(30)
class ReactorTest {

    private static Socket connect(Reactor reactor) throws IOException {
        var socket = new Socket(InetAddress.getLoopbackAddress(), reactor.port());
        socket.setSoTimeout(10_000);
        return socket;
    }

    private static void send(Socket client, String text) throws IOException {
        client.getOutputStream().write(text.getBytes(StandardCharsets.UTF_8));
    }

    private static String echo(Socket client, String text) throws IOException {
        send(client, text);
        return new String(client.getInputStream().readNBytes(text.length()), StandardCharsets.UTF_8);
    }

    /** All connections are open, the first ones say nothing yet, and one thread answers whoever speaks. */
    @Test
    void oneThreadServesManyOpenConnections() throws IOException {
        Set<Thread> threads = ConcurrentHashMap.newKeySet();
        var clients = new ArrayList<Socket>();
        try (var reactor = new Reactor(() -> {
            var echo = new EchoHandler();
            return key -> {
                threads.add(Thread.currentThread());
                echo.ready(key);
            };
        })) {
            try {
                for (int i = 0; i < 20; i++) {
                    clients.add(connect(reactor));
                }
                for (int i = clients.size() - 1; i >= 0; i--) {
                    assertThat(echo(clients.get(i), "order " + i)).isEqualTo("order " + i);
                }
            } finally {
                for (var client : clients) {
                    client.close();
                }
            }
        }
        assertThat(threads).hasSize(1);
    }

    /** More than the buffers of the network take at once: the handler has to wait until writing is possible again. */
    @Test
    void aMessageLargerThanTheBuffersComesBackWhole() throws Exception {
        var message = new byte[20_000_000];
        new Random(1).nextBytes(message);
        try (var reactor = new Reactor(EchoHandler::new);
                var client = connect(reactor)) {
            var writer = Thread.ofVirtual().start(() -> {
                try {
                    client.getOutputStream().write(message);
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            });

            assertThat(client.getInputStream().readNBytes(message.length)).isEqualTo(message);
            writer.join();
        }
    }

    /** The rule of every event loop, shown by breaking it: one handler waits, and nobody is served. */
    @Test
    void aHandlerThatBlocksStopsEverybody() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        Handler blocking = key -> {
            entered.countDown();
            awaitQuietly(release);
            key.channel().close();
        };
        try (var reactor = new Reactor(firstThenEcho(blocking));
                var slow = connect(reactor);
                var other = connect(reactor)) {
            assertThat(echo(other, "before")).isEqualTo("before");
            send(slow, "order");
            entered.await();

            other.setSoTimeout(300);
            assertThatThrownBy(() -> echo(other, "during")).isInstanceOf(SocketTimeoutException.class);

            release.countDown();
            other.setSoTimeout(10_000);
            assertThat(other.getInputStream().readNBytes(6)).isEqualTo("during".getBytes(StandardCharsets.UTF_8));
        }
    }

    @Test
    void aFailingHandlerCostsOneConnection() throws IOException {
        Handler failing = key -> {
            throw new IllegalStateException("the hammer broke");
        };
        try (var reactor = new Reactor(firstThenEcho(failing));
                var unlucky = connect(reactor);
                var other = connect(reactor)) {
            send(unlucky, "order");

            assertThat(closedByServer(unlucky)).isTrue();
            assertThat(echo(other, "still here")).isEqualTo("still here");
        }
    }

    @Test
    void theServerClosesAConnectionTheClientHasFinished() throws IOException {
        try (var reactor = new Reactor(EchoHandler::new);
                var client = connect(reactor)) {
            assertThat(echo(client, "done")).isEqualTo("done");
            client.shutdownOutput();

            assertThat(client.getInputStream().read()).isEqualTo(-1);
        }
    }

    @Test
    void closingEndsOpenConnectionsAndFreesThePort() throws IOException {
        var reactor = new Reactor(EchoHandler::new);
        try (var client = connect(reactor)) {
            assertThat(echo(client, "still here")).isEqualTo("still here");

            reactor.close();

            assertThat(client.getInputStream().read()).isEqualTo(-1);
            assertThatThrownBy(() -> connect(reactor)).isInstanceOf(ConnectException.class);
        }
    }

    /** A connection closed with unread bytes ends with a reset, not with an orderly end of the stream. */
    private static boolean closedByServer(Socket client) {
        try {
            return client.getInputStream().read() == -1;
        } catch (SocketTimeoutException e) {
            return false;
        } catch (IOException e) {
            return true;
        }
    }

    /** Connections are accepted in the order in which they were opened. */
    private static Supplier<Handler> firstThenEcho(Handler first) {
        var isFirst = new AtomicBoolean(true);
        return () -> isFirst.getAndSet(false) ? first : new EchoHandler();
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
