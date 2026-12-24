package de.ibikus.appa.hephaestus.modernjava.patterns.proactor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(30)
class EchoServerTest {

    private static Socket connect(EchoServer server) throws IOException {
        var socket = new Socket(InetAddress.getLoopbackAddress(), server.port());
        socket.setSoTimeout(10_000);
        return socket;
    }

    private static String echo(Socket client, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        client.getOutputStream().write(bytes);
        return new String(client.getInputStream().readNBytes(bytes.length), StandardCharsets.UTF_8);
    }

    /** The first client says nothing until all others are served: a thread that waited for it would serve nobody. */
    @Test
    void oneThreadServesManyOpenConnections() throws IOException {
        var clients = new ArrayList<Socket>();
        try (var server = new EchoServer(1)) {
            try {
                for (int i = 0; i < 20; i++) {
                    clients.add(connect(server));
                }
                for (int i = clients.size() - 1; i >= 0; i--) {
                    assertThat(echo(clients.get(i), "order " + i)).isEqualTo("order " + i);
                }
                assertThat(echo(clients.getFirst(), "again")).isEqualTo("again");
            } finally {
                for (var client : clients) {
                    client.close();
                }
            }
        }
    }

    @Test
    void aMessageLargerThanTheBufferComesBackWhole() throws Exception {
        byte[] message = new byte[1_000_000];
        new Random(1).nextBytes(message);
        try (var server = new EchoServer(1);
                var client = connect(server)) {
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

    @Test
    void closingTheServerEndsOpenConnectionsAndFreesThePort() throws IOException {
        var server = new EchoServer(1);
        try (var client = connect(server)) {
            assertThat(echo(client, "still here")).isEqualTo("still here");

            server.close();

            assertThat(client.getInputStream().read()).isEqualTo(-1);
            assertThatThrownBy(() -> connect(server)).isInstanceOf(ConnectException.class);
        }
    }

    @Test
    void theServerClosesAConnectionTheClientHasFinished() throws IOException {
        try (var server = new EchoServer(1);
                var client = connect(server)) {
            assertThat(echo(client, "done")).isEqualTo("done");
            client.shutdownOutput();

            assertThat(client.getInputStream().read()).isEqualTo(-1);
        }
    }
}
