package de.ibikus.appa.hephaestus.modernjava.patterns.proactor;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.AsynchronousSocketChannel;
import java.nio.channels.CompletionHandler;
import java.util.function.IntConsumer;

/** One client: a read, then writes until the buffer is empty, then the next read. Never two operations at once. */
final class Connection {

    private final AsynchronousSocketChannel client;
    private final ByteBuffer buffer = ByteBuffer.allocate(4096);

    Connection(AsynchronousSocketChannel client) {
        this.client = client;
    }

    // tag::echo[]
    /** The callback runs when the read is over: the bytes are in the buffer already. */
    void read() {
        client.read(buffer, null, whenDone(count -> {
            if (count < 0) {
                close();
            } else {
                buffer.flip();
                write();
            }
        }));
    }

    private void write() {
        client.write(buffer, null, whenDone(count -> {
            if (buffer.hasRemaining()) {
                write();
            } else {
                buffer.clear();
                read();
            }
        }));
    }
    // end::echo[]

    private CompletionHandler<Integer, Void> whenDone(IntConsumer next) {
        return new CompletionHandler<>() {
            @Override
            public void completed(Integer count, Void attachment) {
                next.accept(count);
            }

            @Override
            public void failed(Throwable e, Void attachment) {
                close();
            }
        };
    }

    private void close() {
        try {
            client.close();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
