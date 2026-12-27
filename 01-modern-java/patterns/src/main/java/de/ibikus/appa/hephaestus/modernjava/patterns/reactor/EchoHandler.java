package de.ibikus.appa.hephaestus.modernjava.patterns.reactor;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.SocketChannel;

/** Sends back what it receives. Between two calls the state of the conversation is in the fields, not on a stack. */
public final class EchoHandler implements Handler {

    private final ByteBuffer buffer = ByteBuffer.allocate(4096);

    /** The reactor says "you can read now"; the bytes are still in the network layer and are fetched here. */
    @Override
    public void ready(SelectionKey key) throws IOException {
        var client = (SocketChannel) key.channel();
        if (key.isReadable()) {
            if (client.read(buffer) < 0) {
                client.close();
                return;
            }
            buffer.flip();
        }
        client.write(buffer);
        if (buffer.hasRemaining()) {
            key.interestOps(SelectionKey.OP_WRITE); // the client reads too slowly: come back when there is room
        } else {
            buffer.clear();
            key.interestOps(SelectionKey.OP_READ);
        }
    }
}
