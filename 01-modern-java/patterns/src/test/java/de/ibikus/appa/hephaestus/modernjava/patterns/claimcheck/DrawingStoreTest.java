package de.ibikus.appa.hephaestus.modernjava.patterns.claimcheck;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DrawingStoreTest {

    @TempDir
    private Path directory;

    private static byte[] drawing(int bytes) {
        var drawing = new byte[bytes];
        new Random(1).nextBytes(drawing);
        return drawing;
    }

    @Test
    void theChannelCarriesAClaimAndTheReceiverStillGetsTheDrawing() throws IOException {
        var store = new DrawingStore(directory);
        var channel = new ArrayDeque<OrderMessage>();
        var drawing = drawing(5_000_000);

        channel.add(new OrderMessage("order-1", store.check(drawing)));
        var received = channel.remove();

        assertThat(received.toString().length()).isLessThan(200);
        assertThat(new DrawingStore(directory).redeem(received.drawing())).isEqualTo(drawing);
    }

    @Test
    void theSameDrawingIsStoredOnce() throws IOException {
        var store = new DrawingStore(directory);

        assertThat(store.check(drawing(100))).isEqualTo(store.check(drawing(100)));

        try (var files = Files.list(directory)) {
            assertThat(files).hasSize(1);
        }
    }

    /** The price of the pattern: message and body live apart, and the body can be gone or changed. */
    @Test
    void aDrawingThatIsGoneOrChangedIsNoticed() throws IOException {
        var store = new DrawingStore(directory);
        var claim = store.check(drawing(100));

        Files.write(directory.resolve(claim.sha256()), drawing(99));
        assertThatThrownBy(() -> store.redeem(claim)).isInstanceOf(IOException.class);

        Files.delete(directory.resolve(claim.sha256()));
        assertThatThrownBy(() -> store.redeem(claim)).isInstanceOf(NoSuchFileException.class);
    }

    /** A claim comes from a message, so from outside: it must not lead to another file. */
    @Test
    void aClaimIsNotAPath() {
        assertThatThrownBy(() -> new Claim("../../etc/passwd")).isInstanceOf(IllegalArgumentException.class);
    }
}
